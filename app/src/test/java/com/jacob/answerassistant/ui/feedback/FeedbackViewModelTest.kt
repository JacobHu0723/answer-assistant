package com.jacob.answerassistant.ui.feedback

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeedbackViewModelTest {
    private val repository = mockk<FeedbackRepository>()
    private val posts = mutableListOf<FeedbackPost>()
    private val draft = FeedbackState(text = "建议增加横屏模式", accepted = true)
    private lateinit var model: FeedbackViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { repository.history() } returns emptyList()
        model = FeedbackViewModel(repository)
    }

    @After
    fun finish() {
        Dispatchers.resetMain()
    }

    @Test
    fun require_user_consent_nonempty_description_and_matching_size() {
        assertThat(model.state.value.includeDevice).isFalse()
        assertThat(model.state.value.accepted).isFalse()
        for (state in listOf(draft.copy(accepted = false), draft.copy(text = "  \n"), draft.copy(text = "a".repeat(2001)))) {
            model.edit(state)
            model.submit()
        }
        coVerify(exactly = 0) { repository.send(any()) }
        assertThat(draft.copy(text = "a".repeat(2000)).canSend).isTrue()
    }

    @Test
    fun preverification_is_private_requires_consent_and_waits_for_submit() {
        coEvery { repository.send(capture(posts)) } throws IOException()
        model.edit(draft.copy(accepted = false))
        assertThat(model.challenge.value).isNull()
        model.edit(draft)
        val request = checkNotNull(model.challenge.value)
        model.verified(request, "first-proof")
        assertThat(posts).isEmpty()
        assertThat(model.state.value.busy).isFalse()
        model.submit()
        assertThat(posts.single().proof).isEqualTo("first-proof")
        assertThat(posts.single().id).isEqualTo(request.draftId)
        model.submit()
        assertThat(model.state.value.verifying).isTrue()
        assertThat(posts).hasSize(1)
        model.verified(request, "late")
        assertThat(posts).hasSize(1)
        finishVerification()
        assertThat(posts).hasSize(2)
        assertThat(posts.last().proof).isNotEqualTo("first-proof")
        assertThat(posts.last().id).isEqualTo(request.draftId)
    }

    @Test
    fun revoked_consent_edits_cancellation_and_failed_verification_discard_stale_proofs() {
        model.edit(draft)
        val one = checkNotNull(model.challenge.value)
        model.edit(draft.copy(accepted = false))
        assertThat(model.challenge.value).isNull()
        model.verified(one, "stale")
        model.edit(draft)
        val two = checkNotNull(model.challenge.value)
        model.verified(two, "old-proof")
        model.edit(draft.copy(text = "已修改"))
        val three = checkNotNull(model.challenge.value)
        assertThat(three.draftId).isNotEqualTo(one.draftId)
        model.submit()
        model.cancelVerification()
        model.verified(three, "stale")
        assertThat(model.state.value.busy).isFalse()
        model.submit()
        model.verified(checkNotNull(model.challenge.value), null)
        assertThat(model.state.value.error).contains("验证")
        assertThat(model.state.value.text).isEqualTo("已修改")
        assertThat(model.state.value.canSend).isTrue()
        coVerify(exactly = 0) { repository.send(any()) }
    }

    private fun finishVerification() {
        model.verified(checkNotNull(model.challenge.value), "test-proof")
    }

    @Test
    fun double_tap_can_send_only_once_and_success_clears_draft_and_updates_history() {
        val gate = CompletableDeferred<FeedbackReceipt>()
        coEvery { repository.send(capture(posts)) } coAnswers { gate.await() }
        model.edit(draft)
        model.submit()
        model.submit()
        assertThat(posts).isEmpty()
        finishVerification()
        model.edit(draft.copy(text = "wrong draft"))
        assertThat(model.state.value.submitting).isTrue()
        assertThat(posts).hasSize(1)
        assertThat(posts.single().device).isNull()
        assertThat(posts.single().image).isNull()
        val receipt = FeedbackReceipt(1L, draft.kind, 444L)
        every { repository.history() } returns listOf(receipt)
        gate.complete(receipt)
        assertThat(model.state.value).isEqualTo(FeedbackState(receipt = receipt, history = listOf(receipt)))
        model.submit()
        assertThat(posts).hasSize(1)
    }

    @Test
    fun retries_reuse_the_id_until_the_contents_change() {
        coEvery { repository.send(capture(posts)) } throws IOException("synthetic timeout")
        model.edit(draft)
        model.submit()
        finishVerification()
        assertThat(model.state.value.error).doesNotContain("synthetic timeout")
        assertThat(model.state.value.text).isEqualTo(draft.text)
        model.submit()
        finishVerification()
        model.edit(draft.copy(text = "another idea", includeDevice = true))
        model.submit()
        finishVerification()
        assertThat(posts).hasSize(3)
        assertThat(posts[0].id).isEqualTo(posts[1].id)
        assertThat(posts[2].id).isNotEqualTo(posts[1].id)
        assertThat(posts[2].device).isEqualTo(model.device)
    }

    @Test
    fun transport_and_service_failures_have_safe_actionable_messages_and_keep_the_photo() {
        val content = draft.copy(image = byteArrayOf(23), includeDevice = true)
        model.edit(content)
        for ((failure, expected) in listOf(
            UnknownHostException("private-host") to "网络",
            SocketTimeoutException("private-host") to "超时",
            SSLHandshakeException("private-host") to "安全连接",
            FeedbackFailure(502, "attachment") to "图片",
            FeedbackFailure(502, "issue") to "GitHub",
            FeedbackFailure(503) to "服务",
            FeedbackFailure(403) to "网络",
            FeedbackFailure(403, "verification") to "验证",
            FeedbackFailure(503, "verification") to "验证",
            FeedbackFailure(502, "private-host") to "服务",
        )) {
            coEvery { repository.send(capture(posts)) } throws failure
            model.submit()
            finishVerification()
            assertThat(model.state.value.error).contains(expected)
            assertThat(model.state.value.error).doesNotContain("private-host")
            assertThat(model.state.value.copy(error = null)).isEqualTo(content)
        }
        assertThat(posts.map { it.id }.distinct()).hasSize(1)
    }

    @Test
    fun a_new_attachment_requires_fresh_consent_and_can_never_be_submitted_while_preparing() {
        val gate = CompletableDeferred<ByteArray>()
        coEvery { repository.prepare(any()) } coAnswers { gate.await() }
        coEvery { repository.send(capture(posts)) } throws FeedbackFailure(429)
        model.edit(draft)
        model.selectPhoto(Uri.parse("content://picker/1"))
        model.selectPhoto(Uri.parse("content://picker/2"))
        model.submit()
        assertThat(model.state.value.preparing).isTrue()
        assertThat(model.state.value.accepted).isFalse()
        val image = byteArrayOf(1, 2, 3)
        gate.complete(image)
        model.submit()
        assertThat(posts).isEmpty()
        model.edit(model.state.value.copy(accepted = true))
        model.submit()
        finishVerification()
        assertThat(posts.single().image).isEqualTo(image)
        assertThat(model.state.value.image).isEqualTo(image)
        assertThat(model.state.value.error).contains("限制")
        coVerify(exactly = 1) { repository.prepare(any()) }
    }

    @Test
    fun unreadable_photo_never_discards_the_text_or_leaves_a_stale_image() {
        coEvery { repository.prepare(any()) } throws IOException("unavailable")
        model.edit(draft)
        model.selectPhoto(Uri.parse("content://picker/unreadable"))
        assertThat(model.state.value.error).contains("图片")
        assertThat(model.state.value.image).isNull()
        assertThat(model.state.value.text).isEqualTo(draft.text)
        assertThat(model.state.value.busy).isFalse()
        assertThat(model.state.value.canSend).isFalse()
    }

    @Test
    fun accidentally_pasted_credentials_are_blocked_before_upload() {
        model.edit(draft.copy(text = "测试失败，API Key = sk-" + "x".repeat(26)))
        assertThat(model.challenge.value).isNull()
        model.submit()
        coVerify(exactly = 0) { repository.send(any()) }
        assertThat(model.state.value.error).contains("密钥")
    }
}
