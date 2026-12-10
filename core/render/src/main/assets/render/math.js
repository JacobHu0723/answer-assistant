/**
 * Text-level math protection for the renderer page.
 *
 * Inline formulas stay inside the Markdown pass, so Markdown must never see their insides: a `*`
 * in `$U_i^*$` opens an emphasis run, which both deletes the asterisk and splits the `$` pair
 * across two text nodes — and KaTeX's auto-render pairs delimiters inside a single text node, so
 * the formula is left on screen as raw source. Escaping leaves the rendered text unchanged
 * (`\*` comes back as `*`) while keeping each formula in one node.
 *
 * Display math (`$$…$$`) is extracted before Markdown by `render.js` and never reaches here.
 */
(function (global) {
    'use strict';

    var INLINE_MATH = /\$([^\n$]+?)\$/g;
    // A formula is ASCII or Greek. Chinese between two dollar signs is prose or a price range,
    // except inside `\text{…}`, where Chinese is the point.
    var TEXT_GROUP = /\\text\s*\{[^{}]*\}/g;
    var NOT_MATH = /[\u3000-\u303F\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF\uFF00-\uFFEF]/;
    var MIDDLE_DOT = /\u00B7/g;
    var MATH_MIDDLE_DOT = '\u22C5';
    // A `$` the source escaped (`\$5`) is literal text, not a delimiter. It is swapped out before
    // pairing so it cannot consume the opening `$` of a later formula
    // (`\u6210\u672C \$5\uFF0C\u5355\u4F4D $V\u00B7min/r$`), then restored unchanged.
    var ESCAPED_DOLLAR = /\\\$/g;
    var ESCAPED_DOLLAR_TOKEN = '\u0002ESCDOLLAR\u0002';

    function maskEscapedDollars(text) {
        return String(text).replace(ESCAPED_DOLLAR, ESCAPED_DOLLAR_TOKEN);
    }

    function unmaskEscapedDollars(text) {
        return String(text).split(ESCAPED_DOLLAR_TOKEN).join('\\$');
    }

    /**
     * Whether a `$…$` body is a formula rather than two dollar signs that happen to bracket
     * ordinary text. Escaping is a no-op for bodies with no `*` or `_`, so a false negative only
     * matters for formulas that carry one — and a formula never hugs its delimiters with spaces.
     * `价格 $5 和 *重点* 到 $10` is the case this keeps working.
     */
    function looksLikeMath(body) {
        if (body.length === 0 || /^\s/.test(body) || /\s$/.test(body)) {
            return false;
        }
        return !NOT_MATH.test(body.replace(TEXT_GROUP, ''));
    }

    /**
     * Whether the mark at [offset] is escaped by an odd run of backslashes. An even run means the
     * backslashes are themselves literal (`\\*` is a `\` followed by a live `*`), so the mark still
     * needs escaping.
     */
    function isEscapedAt(text, offset) {
        var count = 0;
        var index = offset - 1;
        while (index >= 0 && text.charAt(index) === '\\') {
            count += 1;
            index -= 1;
        }
        return count % 2 === 1;
    }

    /**
     * Escapes `*` and `_` inside every complete inline formula. A character that already carries
     * an odd run of backslashes is left alone: doubling it would turn `\*` into `\\*`, a fresh
     * emphasis run. A `$` the source already escaped (`\$5`) is masked out before pairing, so it
     * is neither a delimiter nor an opening delimiter for the next formula.
     *
     * Every backslash in the body is doubled first. Markdown processes that body before KaTeX
     * sees it and collapses `\\` to `\`, deletes `\&`, `\{`, `\|`…; a matrix row break
     * (`\begin{vmatrix} a \\ b \end{vmatrix}`) would lose its break and put every row on one
     * line. Doubling makes the Markdown pass give each backslash back unchanged.
     */
    function escapeInlineMath(text) {
        var masked = maskEscapedDollars(text);
        var escaped = masked.replace(INLINE_MATH, function (match, body) {
            if (!looksLikeMath(body)) {
                return match;
            }
            var doubled = body.replace(/\\/g, '\\\\');
            return '$' + doubled.replace(/[*_]/g, function (mark, markOffset, markWhole) {
                return isEscapedAt(markWhole, markOffset) ? mark : '\\' + mark;
            }) + '$';
        });
        return unmaskEscapedDollars(escaped);
    }

    /**
     * KaTeX 0.16.11 registers U+00B7 as a macro that expands to `\cdotp`, which is undefined in
     * text mode; inside `\text{…}` it therefore paints the literal source in red. U+22C5 has no
     * such macro and renders as the same dot in both modes.
     */
    function normalizeMathBody(body) {
        return String(body).replace(MIDDLE_DOT, MATH_MIDDLE_DOT);
    }

    /**
     * Applies `normalizeMathBody` to every complete `$…$` pair the same way `escapeInlineMath`
     * walks them: a source-escaped `\$` is masked out before pairing, and a body that is not a
     * formula (`价格 $5 … $10`) is left alone.
     */
    function normalizeInlineMath(text) {
        var masked = maskEscapedDollars(text);
        var normalized = masked.replace(INLINE_MATH, function (match, body) {
            if (!looksLikeMath(body)) {
                return match;
            }
            return '$' + normalizeMathBody(body) + '$';
        });
        return unmaskEscapedDollars(normalized);
    }

    global.AnswerMath = {
        escapeInlineMath: escapeInlineMath,
        looksLikeMath: looksLikeMath,
        normalizeMathBody: normalizeMathBody,
        normalizeInlineMath: normalizeInlineMath
    };
})(typeof window !== 'undefined' ? window : this);
