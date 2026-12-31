/**
 * Offline Markdown + KaTeX renderer page.
 *
 * Exposes window.AnswerRender.setMarkdown / appendChunk / setTheme /
 * scrollToBottom. Complete display math ($$...$$) is extracted before the
 * Markdown pass so multi-line formulas survive markdown-it's line breaks.
 * Unclosed display math is deliberately left as plain text until the closing
 * delimiter arrives.
 */
(function () {
    'use strict';

    var DISPLAY_MATH = /\$\$([\s\S]+?)\$\$/g;
    var TOKEN_PREFIX = '@@KATEXBLOCK';
    var TOKEN_SUFFIX = '@@';

    var renderer = window.markdownit({
        html: false,
        linkify: true,
        breaks: true
    });
    var content = document.getElementById('content');
    var markdown = '';
    var stickToBottom = true;
    var lastReportedHeight = -1;
    var heightReportScheduled = false;
    // The page starts with an empty selection, so false is the correct initial state: a stray
    // empty-selection event at load must not be reported as a release.
    var lastSelectionState = false;
    var pendingWhileSelected = '';
    // Last rect payload handed to the host. Scrolling a formula re-measures without moving its
    // rect, so comparing the payload keeps a scroll gesture from posting a report per frame.
    var lastReportedRects = null;
    var stats = {
        appendCalls: 0,
        // Incremented by every scroll-state measurement. A monotonic "something was measured"
        // signal, kept for callers that only need that much.
        scrollStateUpdates: 0,
        // Bumped whenever the scroll marks need recomputing: every render that rebuilds #content,
        // and every variant/question switch that changes which formulas overflow. Tests wait for
        // the measurement of *this* version, because "the mark says no" and "nothing has looked
        // yet" are indistinguishable in the class list, and a measurement of the previous DOM
        // landing after a test's mutation would otherwise satisfy the wait with stale marks.
        scrollStateVersion: 0,
        // The scrollStateVersion the last measurement saw.
        measuredVersion: 0
    };

    function isNearBottom() {
        var scrollBottom = window.scrollY + window.innerHeight;
        return scrollBottom >= document.documentElement.scrollHeight - 64;
    }

    function scrollToBottom() {
        // Detail grows to fit its contents. Only the floating panel scrolls inside the WebView.
        if (document.documentElement.getAttribute('data-variant') === 'detail') {
            return;
        }
        window.scrollTo(0, document.documentElement.scrollHeight);
    }

    /**
     * Reports whether streaming follows the newest text. The host shows its explicit
     * 跟随 button only while this is false.
     */
    function reportFollowState() {
        try {
            if (window.AnswerAndroid &&
                typeof window.AnswerAndroid.onFollowState === 'function') {
                window.AnswerAndroid.onFollowState(stickToBottom);
            }
        } catch (error) {
            // Reporting is best-effort; never break rendering.
        }
    }

    function renderMath() {
        if (typeof window.renderMathInElement !== 'function') {
            return;
        }
        try {
            window.renderMathInElement(content, {
                delimiters: [
                    { left: '$$', right: '$$', display: true },
                    { left: '$', right: '$', display: false }
                ],
                throwOnError: false,
                strict: false
            });
        } catch (error) {
            // Malformed math must never break the surrounding answer text.
        }
    }

    /**
     * Replaces complete display-math blocks with plain-text tokens that
     * survive markdown-it, keeping the formula source for later rendering.
     * Fenced and inline code spans are stashed first so literal "$$" inside
     * code samples is never treated as math.
     */
    function extractDisplayMath(text) {
        var blocks = [];
        var stashed = [];

        function stash(segment) {
            stashed.push(segment);
            return '\u0001STASH' + (stashed.length - 1) + '\u0001';
        }

        var protectedText = text
            .replace(/```[\s\S]*?```/g, stash)
            .replace(/~~~[\s\S]*?~~~/g, stash)
            .replace(/`[^`\n]+`/g, stash);

        var stripped = protectedText.replace(DISPLAY_MATH, function (match, body) {
            blocks.push(body);
            return '\n\n' + TOKEN_PREFIX + (blocks.length - 1) + TOKEN_SUFFIX + '\n\n';
        });

        // Inline formulas stay in the Markdown pass, so Markdown must not see inside them: a `*`
        // in `$U_i^*$` opens emphasis, which deletes the asterisk and splits the `$` pair across
        // two text nodes, leaving the raw source on screen. Code spans are still stashed here.
        if (window.AnswerMath) {
            stripped = window.AnswerMath.escapeInlineMath(stripped);
            stripped = window.AnswerMath.normalizeInlineMath(stripped);
        }

        stripped = stripped.replace(/\u0001STASH(\d+)\u0001/g, function (match, index) {
            return stashed[Number(index)];
        });

        return { text: stripped, blocks: blocks };
    }

    function renderDisplayMath(blocks) {
        if (typeof window.katex === 'undefined') {
            return;
        }
        blocks.forEach(function (body, index) {
            var html;
            try {
                var source = window.AnswerMath
                    ? window.AnswerMath.normalizeMathBody(body)
                    : body;
                html = window.katex.renderToString(source.trim(), {
                    displayMode: true,
                    throwOnError: false,
                    strict: false
                });
            } catch (error) {
                html = null;
            }
            if (html === null) {
                return;
            }
            var holder = document.createElement('span');
            holder.innerHTML = html;
            replaceTextToken(TOKEN_PREFIX + index + TOKEN_SUFFIX, holder.firstChild || holder);
        });
    }

    function replaceTextToken(token, replacement) {
        var walker = document.createTreeWalker(content, NodeFilter.SHOW_TEXT);
        while (walker.nextNode()) {
            var node = walker.currentNode;
            var index = node.nodeValue.indexOf(token);
            if (index === -1) {
                continue;
            }
            var parent = node.parentNode;
            if (parent && parent.tagName === 'P' && parent.textContent.trim() === token) {
                parent.parentNode.replaceChild(replacement, parent);
                return;
            }
            var fragment = document.createDocumentFragment();
            fragment.appendChild(document.createTextNode(node.nodeValue.slice(0, index)));
            fragment.appendChild(replacement);
            fragment.appendChild(document.createTextNode(node.nodeValue.slice(index + token.length)));
            parent.replaceChild(fragment, node);
            return;
        }
    }

    /**
     * Painted extent of the question card's content. Inline KaTeX boxes with limits are taller
     * than their line boxes, so the content element's own height under-reports what the card
     * must reserve; the union of the content box and every descendant box is the real height.
     */
    function questionExtent() {
        var rect = content.getBoundingClientRect();
        var top = rect.top;
        var bottom = rect.bottom;
        var nodes = content.querySelectorAll('*');
        for (var i = 0; i < nodes.length; i += 1) {
            var box = nodes[i].getBoundingClientRect();
            if (box.width === 0 && box.height === 0) {
                continue;
            }
            if (box.top < top) {
                top = box.top;
            }
            if (box.bottom > bottom) {
                bottom = box.bottom;
            }
        }
        return Math.ceil(bottom - top);
    }

    /**
     * Posts the rendered content height (CSS px) to the host, only when it changed.
     * The `AnswerAndroid` interface is absent in the overlay and in browser previews.
     */
    function reportContentHeight() {
        var isQuestion = document.documentElement.getAttribute('data-question') === 'true';
        var height = isQuestion
            ? questionExtent()
            : Math.ceil(content.getBoundingClientRect().height);
        if (height === lastReportedHeight) {
            return;
        }
        lastReportedHeight = height;
        try {
            if (window.AnswerAndroid &&
                typeof window.AnswerAndroid.onContentHeight === 'function') {
                window.AnswerAndroid.onContentHeight(height);
            }
        } catch (error) {
            // Reporting is best-effort; never break rendering.
        }
    }

    /**
     * Marks display formulas that scroll horizontally so the page can fade their right edge.
     * The question card cannot scroll (its WebView drops touch), so it never gets the mark.
     */
    function updateMathScrollState() {
        stats.scrollStateUpdates += 1;
        stats.measuredVersion = stats.scrollStateVersion;
        var isQuestion = document.documentElement.getAttribute('data-question') === 'true';
        var blocks = content.querySelectorAll('.katex-display');
        for (var i = 0; i < blocks.length; i += 1) {
            var block = blocks[i];
            var scrollable = !isQuestion && block.scrollWidth > block.clientWidth + 1;
            var atEnd = block.scrollLeft + block.clientWidth >= block.scrollWidth - 1;
            block.classList.toggle('is-scrollable', scrollable);
            block.classList.toggle('is-scrolled-end', scrollable && atEnd);
        }
        reportScrollableRects();
    }

    /**
     * The viewport rect of every display formula that can scroll horizontally, in CSS px (which
     * equal dp in this page). The host uses these to tell a horizontal drag that starts on a
     * formula from one that starts on ordinary text. The page itself never scrolls in the detail
     * page, so viewport coordinates need no scroll offset; a self-scrolling host would.
     */
    function collectScrollableRects() {
        var rects = [];
        var blocks = content.querySelectorAll('.katex-display.is-scrollable');
        for (var i = 0; i < blocks.length; i += 1) {
            var rect = blocks[i].getBoundingClientRect();
            rects.push([
                Math.round(rect.left),
                Math.round(rect.top),
                Math.round(rect.right),
                Math.round(rect.bottom)
            ]);
        }
        return rects;
    }

    /** Hands the rects to the host, skipping identical payloads. Best-effort, like the rest. */
    function reportScrollableRects() {
        var json = JSON.stringify(collectScrollableRects());
        if (json === lastReportedRects) {
            return;
        }
        lastReportedRects = json;
        try {
            if (window.AnswerAndroid &&
                typeof window.AnswerAndroid.onScrollableRects === 'function') {
                window.AnswerAndroid.onScrollableRects(json);
            }
        } catch (error) {
            // Reporting is best-effort; never break rendering.
        }
    }

    /**
     * Recomputes the scroll marks after the next two frames, without touching the height
     * report: a variant or question-card switch changes the type scale, and with it which
     * formulas overflow.
     */
    function scheduleMathScrollState() {
        stats.scrollStateVersion += 1;
        window.requestAnimationFrame(function () {
            window.requestAnimationFrame(updateMathScrollState);
        });
    }

    /**
     * Waits two animation frames after a render so layout and KaTeX DOM work are done
     * before measuring. Coalesces overlapping requests into a single report.
     */
    function scheduleContentHeightReport() {
        if (heightReportScheduled) {
            return;
        }
        heightReportScheduled = true;
        window.requestAnimationFrame(function () {
            window.requestAnimationFrame(function () {
                heightReportScheduled = false;
                updateMathScrollState();
                reportContentHeight();
            });
        });
    }

    if (document.fonts && document.fonts.ready && typeof document.fonts.ready.then === 'function') {
        document.fonts.ready.then(function () {
            scheduleContentHeightReport();
        });
    }

    if (typeof window.ResizeObserver === 'function') {
        new window.ResizeObserver(function () {
            scheduleContentHeightReport();
        }).observe(content);
    }

    /** Copies only the code text, never the copy control itself. */
    function codeText(pre) {
        var clone = pre.cloneNode(true);
        var control = clone.querySelector('.code-copy');
        if (control && control.parentNode) {
            control.parentNode.removeChild(control);
        }
        return clone.textContent;
    }

    /**
     * Adds a 「复制」 control to every rendered code block (Spec §9). Without the
     * `AnswerAndroid.onCopyCode` bridge (browser preview) it degrades silently and
     * leaves the blocks untouched, so text selection keeps working.
     */
    function decorateCodeBlocks() {
        if (!window.AnswerAndroid ||
            typeof window.AnswerAndroid.onCopyCode !== 'function') {
            return;
        }
        var blocks = content.querySelectorAll('pre');
        for (var i = 0; i < blocks.length; i += 1) {
            var pre = blocks[i];
            if (pre.getAttribute('data-copy-decorated') === '1') {
                continue;
            }
            pre.setAttribute('data-copy-decorated', '1');
            var control = document.createElement('button');
            control.type = 'button';
            control.className = 'code-copy';
            control.textContent = '复制';
            control.setAttribute('aria-label', '复制代码');
            control.addEventListener('click', (function (target, button) {
                return function (event) {
                    event.preventDefault();
                    event.stopPropagation();
                    try {
                        window.AnswerAndroid.onCopyCode(codeText(target));
                    } catch (error) {
                        // The bridge may disappear on release; never break rendering.
                        return;
                    }
                    button.textContent = '已复制';
                    window.setTimeout(function () {
                        button.textContent = '复制';
                    }, 1200);
                };
            })(pre, control));
            pre.appendChild(control);
        }
    }

    /**
     * Marks the final 「答案：…」 paragraph as the result pill (the prototype's `.result`),
     * so the conclusion reads as a highlighted block instead of body text. Only the last
     * such paragraph qualifies; earlier ones are usually section headings.
     */
    function decorateResult() {
        var paragraphs = content.querySelectorAll('p');
        var last = null;
        for (var i = 0; i < paragraphs.length; i += 1) {
            var strong = paragraphs[i].firstElementChild;
            if (!strong || strong.tagName !== 'STRONG') {
                continue;
            }
            var label = strong.textContent.replace(/[：:\s]/g, '');
            if (label === '答案' || label === '最终答案' || label === '结果') {
                last = paragraphs[i];
            }
        }
        if (last) {
            last.classList.add('result');
        }
    }

    function render() {
        var extracted = extractDisplayMath(markdown);
        content.innerHTML = renderer.render(extracted.text);
        renderDisplayMath(extracted.blocks);
        renderMath();
        decorateCodeBlocks();
        decorateResult();
        // Measure now, not in the deferred callback: the rebuild dropped every scroll mark, and
        // until it is recomputed the formulas carry `touch-action: auto`, so a diagonal drag
        // starting in that window is still stolen by the page's vertical scroll. Streaming
        // re-renders every ~100ms, so the deferred version left the lock off about a third of the
        // time. Reading layout here costs the same work, just earlier; the scheduled pass stays
        // for the height report.
        stats.scrollStateVersion += 1;
        updateMathScrollState();
        scheduleContentHeightReport();
    }

    function appendChunk(chunk) {
        stats.appendCalls += 1;
        if (!chunk) {
            return;
        }
        markdown += chunk;
        if (hasTextSelection()) {
            // Re-rendering rebuilds #content and would destroy the selection the user is holding.
            pendingWhileSelected += chunk;
            return;
        }
        var follow = stickToBottom || isNearBottom();
        render();
        if (follow) {
            scrollToBottom();
        }
    }

    function hasTextSelection() {
        var selection = window.getSelection();
        return !!selection && selection.rangeCount > 0 && String(selection).length > 0;
    }

    function flushPendingWhileSelected() {
        if (!pendingWhileSelected) {
            return;
        }
        pendingWhileSelected = '';
        var follow = stickToBottom || isNearBottom();
        render();
        if (follow) {
            scrollToBottom();
        }
    }

    function reportSelectionState() {
        var hasSelection = hasTextSelection();
        if (hasSelection === lastSelectionState) {
            return;
        }
        lastSelectionState = hasSelection;
        if (!hasSelection) {
            flushPendingWhileSelected();
        }
        try {
            if (window.AnswerAndroid &&
                typeof window.AnswerAndroid.onSelectionChanged === 'function') {
                window.AnswerAndroid.onSelectionChanged(hasSelection);
            }
        } catch (error) {
            // Reporting is best-effort; never break rendering.
        }
    }

    /** Drops the page selection and shows anything held back while it existed. */
    function clearSelection() {
        var selection = window.getSelection();
        if (selection) {
            selection.removeAllRanges();
        }
        flushPendingWhileSelected();
    }

    function setMarkdown(text, follow) {
        markdown = typeof text === 'string' ? text : '';
        pendingWhileSelected = '';
        // Decide before rendering: the new content may already be taller than the viewport.
        var shouldFollow = follow === true && (stickToBottom || isNearBottom());
        render();
        if (shouldFollow) {
            scrollToBottom();
        }
    }

    function setTheme(dark) {
        document.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
    }

    /**
     * Typography only: the detail page uses the prototype's `.answer-card` scale, the floating
     * panel keeps the base scale.
     */
    function setVariant(detail) {
        document.documentElement.setAttribute('data-variant', detail ? 'detail' : 'panel');
        if (detail && window.scrollY) {
            window.scrollTo(0, 0);
        }
        // The variant changes the type scale, so which formulas overflow changes with it.
        scheduleMathScrollState();
    }

    /** Background only: drops the page's own fill so the host's glass surface shows through. */
    function setTransparent(transparent) {
        document.documentElement.setAttribute(
            'data-transparent', transparent ? 'true' : 'false');
    }

    /**
     * Question-card layout: body text at the answer card's scale, left-aligned, no page padding,
     * clipped by the host card. Used for the recognized question the detail page shows in place of
     * the screenshot.
     */
    function setQuestion(question) {
        document.documentElement.setAttribute(
            'data-question', question ? 'true' : 'false');
        // The question card drops the scroll mark entirely, so the classes must be recomputed.
        scheduleMathScrollState();
    }

    window.addEventListener('scroll', function () {
        var next = isNearBottom();
        if (next !== stickToBottom) {
            stickToBottom = next;
            reportFollowState();
        }
    }, { passive: true });

    document.addEventListener('selectionchange', reportSelectionState);

    // Scroll does not bubble; capture catches the horizontal scroll of a display formula.
    content.addEventListener('scroll', updateMathScrollState, true);

    window.AnswerRender = {
        setMarkdown: setMarkdown,
        appendChunk: appendChunk,
        setTheme: setTheme,
        setVariant: setVariant,
        setTransparent: setTransparent,
        setQuestion: setQuestion,
        scrollToBottom: scrollToBottom,
        clearSelection: clearSelection,
        getMarkdown: function () { return markdown; },
        scrollableRects: collectScrollableRects,
        stats: stats
    };
})();
