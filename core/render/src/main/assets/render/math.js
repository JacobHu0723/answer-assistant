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

    /**
     * Escapes `*` and `_` inside every complete inline formula. A character that already carries
     * a backslash is left alone: doubling it would turn `\*` into `\\*`, a fresh emphasis run.
     */
    function escapeInlineMath(text) {
        return String(text).replace(INLINE_MATH, function (match, body) {
            return '$' + body.replace(/[*_]/g, function (mark, offset, whole) {
                var alreadyEscaped = offset > 0 && whole.charAt(offset - 1) === '\\';
                return alreadyEscaped ? mark : '\\' + mark;
            }) + '$';
        });
    }

    global.AnswerMath = { escapeInlineMath: escapeInlineMath };
})(typeof window !== 'undefined' ? window : this);
