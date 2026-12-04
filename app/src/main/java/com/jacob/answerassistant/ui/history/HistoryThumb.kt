package com.jacob.answerassistant.ui.history

import com.jacob.answerassistant.data.db.SessionEntity

/** Saved record count and screenshot bytes, used by the clear-history confirmation. */
data class HistoryUsage(val sessionCount: Int, val bytes: Long)

/**
 * The math glyph drawn on a history thumbnail, ported from the prototype's sample cards
 * (x², ∫, △, ∑, f(x)).
 *
 * The glyph is the first formula letter or symbol in the card title; a title without any formula
 * falls back to the first character of the recognized question (then of the title), so every card
 * still shows something meaningful.
 */
fun historyThumbGlyph(session: SessionEntity): String {
    val title = session.title
    formulaGlyph(title)?.let { return it }
    return firstMeaningfulCharacter(session.question)
        ?: firstMeaningfulCharacter(title)
        ?: "?"
}

/**
 * The first formula in [text]: a math symbol (∫, ∑, △, ∠ …) or a Latin variable, kept with its
 * exponent (`x²`) or its argument (`f(x)`), matching the prototype's glyph style. Returns null when
 * the text has no formula.
 */
private fun formulaGlyph(text: String): String? {
    for ((index, char) in text.withIndex()) {
        if (char in MATH_SYMBOLS) return char.toString()
        if (!char.isAsciiLetter()) continue
        return latinGlyphAt(text, index)
    }
    return null
}

/** `f(x)` for a function letter, `x²` for a letter with a superscript, otherwise the letter. */
private fun latinGlyphAt(text: String, index: Int): String {
    val letter = text[index]
    val next = text.getOrNull(index + 1)
    if (next == '(') {
        val close = text.indexOf(')', startIndex = index + 2)
        if (close > index + 2 && close - index <= MAX_FUNCTION_LENGTH) {
            return text.substring(index, close + 1)
        }
    }
    if (next != null && next in SUPERSCRIPTS) {
        var end = index + 1
        while (end < text.length && text[end] in SUPERSCRIPTS) end++
        return text.substring(index, end)
    }
    return letter.toString()
}

/** First letter, digit or CJK character, skipping punctuation, whitespace and emoji. */
private fun firstMeaningfulCharacter(text: String): String? =
    text.firstOrNull { it.isLetterOrDigit() }?.toString()

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

/**
 * Symbols the prototype uses as thumbnail glyphs plus the common ones a question may open with.
 * Operators that are not distinctive (`−`, `=`, `+`) are deliberately absent.
 */
private val MATH_SYMBOLS: Set<Char> = setOf(
    '∫', '∬', '∭', '∮', '∑', '∏', '√', '∛', '∜', '∞', '∂', '∇',
    '△', '▲', '∠', '⊥', '∥', '≌', '∽', '≈', '≠', '≤', '≥', '±', '∓',
    '∈', '∉', '⊂', '⊃', '⊆', '⊇', '∪', '∩', '∅', '∀', '∃',
    'π', 'θ', 'α', 'β', 'γ', 'δ', 'ε', 'λ', 'μ', 'ρ', 'σ', 'τ', 'φ', 'ω',
    'Γ', 'Δ', 'Θ', 'Λ', 'Ξ', 'Π', 'Σ', 'Φ', 'Ψ', 'Ω',
)

private val SUPERSCRIPTS: Set<Char> = setOf('⁰', '¹', '²', '³', '⁴', '⁵', '⁶', '⁷', '⁸', '⁹', 'ⁿ')

/** Longest `f(...)` argument kept as a glyph; longer is an expression, not a function name. */
private const val MAX_FUNCTION_LENGTH = 6

/**
 * Index of the thumbnail gradient for [session], stable across recompositions and process
 * restarts: the prototype cycles its three gradients (t1/t2/t3) across the list.
 */
fun historyThumbGradientIndex(session: SessionEntity): Int {
    val hash = session.id.hashCode()
    return ((hash % THUMB_GRADIENT_COUNT) + THUMB_GRADIENT_COUNT) % THUMB_GRADIENT_COUNT
}

/** Number of thumbnail gradients defined by the theme (`--thumb1..3`). */
const val THUMB_GRADIENT_COUNT = 3
