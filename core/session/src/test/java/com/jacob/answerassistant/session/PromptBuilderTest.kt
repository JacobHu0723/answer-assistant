package com.jacob.answerassistant.session

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.data.db.MessageEntity
import org.junit.Test

class PromptBuilderTest {

    private val builder = PromptBuilder()

    private fun message(
        role: String,
        content: String,
        index: Int,
        status: String = "done",
    ): MessageEntity = MessageEntity(
        id = "message-$index",
        sessionId = "session",
        role = role,
        content = content,
        reasoning = null,
        modelId = null,
        status = status,
        createdAt = index.toLong(),
    )

    @Test
    fun system_prompt_matches_the_product_wording() {
        val prompt = builder.systemPrompt()

        assertThat(prompt).startsWith("你是屏幕题目解答助手。")
        assertThat(prompt).contains("按屏幕从上到下的顺序编号")
        assertThat(prompt).contains("## 第 N 题")
        assertThat(prompt).contains("行内 \$...\$，独立 \$\$...\$\$")
        assertThat(prompt).contains("不寒暄、不写免责声明；除第一行的题目外不重复题目原文")
        assertThat(builder.followUpRule()).isEqualTo(PromptBuilder.FOLLOW_UP_RULE)
    }

    @Test
    fun the_system_prompt_asks_for_the_recognized_question_header() {
        val prompt = builder.systemPrompt()

        assertThat(prompt).contains("【题目】")
        assertThat(prompt).contains("第一行")
    }

    @Test
    fun follow_up_rule_is_appended_to_the_system_prompt_only_for_follow_ups() {
        val firstTurn = builder.build(emptyList(), imageBase64 = "img", newUserText = "请解答截图中的题目")
        val followUp = builder.build(
            history = listOf(message("user", "请解答截图中的题目", 0), message("assistant", "答案", 1)),
            imageBase64 = "img",
            newUserText = "为什么？",
        )

        assertThat(firstTurn.messages.first().content).doesNotContain(PromptBuilder.FOLLOW_UP_RULE)
        assertThat(followUp.messages.first().content).contains(PromptBuilder.FOLLOW_UP_RULE)
    }

    @Test
    fun first_user_message_carries_the_image_and_later_turns_do_not() {
        val prompt = builder.build(
            history = listOf(message("user", "请解答截图中的题目", 0), message("assistant", "答案", 1)),
            imageBase64 = "img",
            newUserText = "为什么？",
        )

        assertThat(prompt.messages.map { it.role }).containsExactly("system", "user", "assistant", "user").inOrder()
        assertThat(prompt.messages[1].imageBase64).isEqualTo("img")
        assertThat(prompt.messages.last().imageBase64).isNull()
        assertThat(prompt.messages.count { it.imageBase64 != null }).isEqualTo(1)
    }

    @Test
    fun assistant_placeholder_messages_are_not_sent() {
        val prompt = builder.build(
            history = listOf(message("user", "请解答截图中的题目", 0), message("assistant", "", 1, "streaming")),
            imageBase64 = "img",
            newUserText = null,
        )

        assertThat(prompt.messages.map { it.role }).containsExactly("system", "user").inOrder()
    }

    @Test
    fun truncation_keeps_system_first_image_and_last_8_turns() {
        val history = buildList {
            add(message("user", "请解答截图中的题目", 0))
            repeat(12) { i ->
                add(message("assistant", "答案 $i", i * 2 + 1))
                add(message("user", "追问 $i", i * 2 + 2))
            }
        }

        val messages = builder.build(history, imageBase64 = "img", newUserText = null)
        val result = builder.truncate(messages.messages, maxEstimatedTokens = 60_000)

        assertThat(result.first().role).isEqualTo("system")
        assertThat(result[1].imageBase64).isNotNull()
        assertThat(result.size).isAtMost(2 + 16)
        assertThat(result[2].content).isEqualTo("答案 4")
    }

    @Test
    fun truncation_drops_the_earliest_non_first_pairs_above_the_budget() {
        val long = "x".repeat(40_000)
        val messages = listOf(
            ChatMessage("system", "sys"),
            ChatMessage("user", "first", imageBase64 = "img"),
            ChatMessage("assistant", "a$long"),
            ChatMessage("user", "b$long"),
            ChatMessage("assistant", "c$long"),
            ChatMessage("user", "d$long"),
        )

        val result = builder.truncate(messages, maxEstimatedTokens = 60_000)

        assertThat(result).hasSize(4)
        assertThat(result.map { it.role }).containsExactly("system", "user", "assistant", "user").inOrder()
        assertThat(result[1].imageBase64).isEqualTo("img")
        assertThat(result[2].content).startsWith("c")
        assertThat(result[3].content).startsWith("d")
    }

    @Test
    fun truncation_keeps_the_head_when_the_image_alone_exceeds_the_budget() {
        val messages = listOf(
            ChatMessage("system", "sys"),
            ChatMessage("user", "first", imageBase64 = "img"),
            ChatMessage("assistant", "answer"),
        )

        val result = builder.truncate(messages, maxEstimatedTokens = 1_000)

        assertThat(result.map { it.role }).containsExactly("system", "user").inOrder()
        assertThat(result[1].imageBase64).isEqualTo("img")
    }

    @Test
    fun a_conversation_beyond_the_context_budget_is_marked_compressed_and_shorter() {
        val history = buildList {
            add(message("user", "请解答截图中的题目", 0))
            repeat(12) { i ->
                add(message("assistant", "答案 $i", i * 2 + 1))
                add(message("user", "追问 $i", i * 2 + 2))
            }
        }

        val result = builder.build(history, imageBase64 = "img", newUserText = null)

        assertThat(result.compressed).isTrue()
        assertThat(result.messages.size).isAtMost(2 + 16)
    }

    @Test
    fun a_short_conversation_is_not_marked_compressed() {
        val result = builder.build(
            history = listOf(message("user", "请解答截图中的题目", 0), message("assistant", "答案", 1)),
            imageBase64 = "img",
            newUserText = "为什么？",
        )

        assertThat(result.compressed).isFalse()
        assertThat(result.messages).hasSize(4)
    }

    @Test
    fun token_estimator_uses_1_5_chars_per_token_and_4000_for_the_image() {
        val estimator = TokenEstimator()

        assertThat(estimator.estimate(ChatMessage("user", "x".repeat(1_500)))).isEqualTo(1_000)
        assertThat(estimator.estimate(ChatMessage("user", "", imageBase64 = "img"))).isEqualTo(4_000)
        assertThat(estimator.estimate(ChatMessage("user", "x".repeat(1_500), imageBase64 = "img")))
            .isEqualTo(5_000)
        assertThat(estimator.estimate(listOf(ChatMessage("user", "x".repeat(1_500)), ChatMessage("assistant", ""))))
            .isEqualTo(1_000)
    }
}
