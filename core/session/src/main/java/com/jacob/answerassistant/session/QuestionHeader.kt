package com.jacob.answerassistant.session

/**
 * The answer split into the recognized question and the answer body.
 *
 * [question] is null when the answer does not open with the capture prompt's `【题目】` marker
 * (a model that ignored the instruction, or a follow-up answer). [body] is what the answer panel
 * and the detail page render: the marker line is never part of it.
 */
data class QuestionSplit(
    val question: String?,
    val body: String,
)

/**
 * Splits the model's answer into its leading `【题目】<question>` header and the answer body.
 *
 * While streaming, a marker line that has not received its newline yet is held back rather than
 * rendered, and a half-streamed marker (`【题`) is held back as well. An answer without the marker
 * is returned untouched, so ordinary answers and follow-ups are never blanked.
 */
fun splitQuestionHeader(answer: String, atEnd: Boolean): QuestionSplit {
    val lines = answer.split('\n')
    val headerIndex = lines.indexOfFirst { it.isNotBlank() }
    if (headerIndex < 0) return QuestionSplit(question = null, body = if (atEnd) answer else "")

    val firstLine = lines[headerIndex].trimStart()
    if (!firstLine.startsWith(QUESTION_MARKER)) {
        // Only a marker still streaming in (`【`, `【题`) is withheld; it has no newline yet.
        val pending = answer.trimStart('\n', ' ')
        if (!atEnd && QUESTION_MARKER.startsWith(pending)) {
            return QuestionSplit(question = null, body = "")
        }
        return QuestionSplit(question = null, body = answer)
    }
    // The header is complete only once its line ends or the stream ends.
    if (!atEnd && lines.lastIndex == headerIndex) return QuestionSplit(question = null, body = "")

    val question = firstLine.removePrefix(QUESTION_MARKER).trim().ifEmpty { null }
    val body = lines.drop(headerIndex + 1).dropWhile { it.isBlank() }.joinToString("\n")
    return QuestionSplit(question = question, body = body)
}

/** Matches the capture prompt's question header. */
const val QUESTION_MARKER = "【题目】"
