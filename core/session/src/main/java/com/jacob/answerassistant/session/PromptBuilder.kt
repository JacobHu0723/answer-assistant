package com.jacob.answerassistant.session

import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.data.db.MessageEntity
import javax.inject.Inject

/**
 * The messages to send plus whether the conversation had to be truncated to fit the context
 * budget. The UI shows 「上下文已压缩」 while the resulting stream is running (Spec §10.6).
 */
data class BuildResult(
    val messages: List<ChatMessage>,
    val compressed: Boolean,
)

/**
 * Builds the chat messages sent to the model and truncates long conversations.
 *
 * A conversation is `system` + the stored user/assistant messages + the new user
 * message. The image is attached to the first user message only, so later turns do
 * not resend it. The follow-up rule is appended to the system prompt once the
 * conversation already contains an answer.
 */
class PromptBuilder @Inject constructor() {

    private val tokenEstimator = TokenEstimator()

    fun systemPrompt(): String = SYSTEM_PROMPT

    fun followUpRule(): String = FOLLOW_UP_RULE

    fun build(
        history: List<MessageEntity>,
        imageBase64: String,
        newUserText: String?,
        source: String? = null,
    ): BuildResult {
        val hasPreviousAnswer = history.any { it.role == ROLE_ASSISTANT && it.content.isNotBlank() }
        val system = if (source == CAMERA_SOURCE) {
            CAMERA_PROMPT + if (hasPreviousAnswer) "\n\n结合原照片和已有答案，只回答用户追问的部分。用户指定题号时改答指定题目。" else ""
        } else if (hasPreviousAnswer) systemPrompt() + "\n\n" + followUpRule() else systemPrompt()

        val messages = mutableListOf(ChatMessage(role = ROLE_SYSTEM, content = system))
        var imageAttached = false

        for (message in history) {
            when (message.role) {
                ROLE_USER -> {
                    messages += ChatMessage(
                        role = ROLE_USER,
                        content = message.content,
                        imageBase64 = nextImage(imageBase64, imageAttached).also { if (it != null) imageAttached = true },
                    )
                }
                ROLE_ASSISTANT -> {
                    // Skip the empty placeholder of a stream that has not produced text yet.
                    if (message.content.isNotBlank()) {
                        messages += ChatMessage(role = ROLE_ASSISTANT, content = message.content)
                    }
                }
            }
        }

        if (newUserText != null) {
            messages += ChatMessage(
                role = ROLE_USER,
                content = newUserText,
                imageBase64 = nextImage(imageBase64, imageAttached),
            )
        }

        // truncate only drops messages, never rewrites them, so a smaller result means the
        // conversation exceeded the turn or token budget.
        val truncated = truncate(messages)
        return BuildResult(messages = truncated, compressed = truncated.size < messages.size)
    }

    /**
     * Keeps the leading system messages, the first user message (which carries the
     * image) and the last [MAX_CONTEXT_MESSAGES] messages. When the result is still
     * above [maxEstimatedTokens], the earliest messages after the first user message
     * are dropped in pairs; the head is never dropped.
     */
    fun truncate(
        messages: List<ChatMessage>,
        maxEstimatedTokens: Int = DEFAULT_MAX_ESTIMATED_TOKENS,
    ): List<ChatMessage> {
        if (messages.isEmpty()) return emptyList()

        val head = mutableListOf<ChatMessage>()
        var index = 0
        while (index < messages.size && messages[index].role == ROLE_SYSTEM) {
            head += messages[index]
            index++
        }

        val rest = messages.subList(index, messages.size)
        val firstUserIndex = rest.indexOfFirst { it.role == ROLE_USER }
        val tailStart = if (firstUserIndex >= 0) {
            head += rest[firstUserIndex]
            firstUserIndex + 1
        } else {
            0
        }

        var tail = rest.subList(tailStart, rest.size).takeLast(MAX_CONTEXT_MESSAGES)
        var result = head + tail
        while (tail.isNotEmpty() && tokenEstimator.estimate(result) > maxEstimatedTokens) {
            tail = tail.drop(minOf(TURN_MESSAGES, tail.size))
            result = head + tail
        }
        return result
    }

    private fun nextImage(imageBase64: String, alreadyAttached: Boolean): String? =
        if (!alreadyAttached && imageBase64.isNotEmpty()) imageBase64 else null

    companion object {
        const val ROLE_SYSTEM = "system"
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"

        /** Number of trailing messages kept by [truncate]: eight user/assistant turns. */
        const val MAX_CONTEXT_MESSAGES = 16

        /** A user message plus its assistant reply. */
        const val TURN_MESSAGES = 2

        const val DEFAULT_MAX_ESTIMATED_TOKENS = 60_000

        const val CAMERA_SOURCE = "camera"
        const val CAMERA_QUESTION = "请解答照片中央的题目"

        private const val ANSWER_RULES = """2. 逐题作答：
   - 选择题：先给「答案：X」（多选给全部选项），再用 1–3 句说明依据。
   - 填空/判断题：给「答案：…」，必要时一句话说明。
   - 解答/计算题：给完整推导步骤，关键步骤写公式，最后给结论。
3. 输出 Markdown；数学公式一律用 LaTeX：行内 $...$，独立 $$...$$。
4. 第一行必须是 `【题目】` 加识别到的题目原文（多题时按题号用分号隔开，只写题干，不写答案），这一行用于历史记录标题；从第二行开始作答。
5. 多题时每题以 `## 第 N 题` 开头；只有一道题时直接作答，不加编号。
6. 看不清、被遮挡或条件不足时，明确说明缺少什么；不要编造题目、选项或条件。
7. 语言与题目一致，默认中文。不寒暄、不写免责声明；除第一行的题目外不重复题目原文。"""

        const val SYSTEM_PROMPT = """你是屏幕题目解答助手。用户会发来一张手机截图，可能包含一道或多道题（单选、多选、填空、判断、解答/计算等），学科不限。

任务：
1. 找出截图中所有题目，按屏幕从上到下的顺序编号；忽略与题目无关的 UI、弹窗、广告、聊天记录、状态栏。
$ANSWER_RULES"""

        private const val CAMERA_PROMPT = """你是拍照解题助手。用户会发来一张完整照片。

任务：
1. 首次作答仅解答画面中央最可能的那一道题，保留其全部小问。结合整张照片中相关的题干、选项、图表和已知条件，忽略相邻的独立题目。无法确定目标时请用户指定题号。
$ANSWER_RULES"""

        const val FOLLOW_UP_RULE = "结合原截图与已有答案回答追问。只回答被问到的部分，不要重复完整答案；若追问与截图内容矛盾，以截图为准并指出。"
    }
}
