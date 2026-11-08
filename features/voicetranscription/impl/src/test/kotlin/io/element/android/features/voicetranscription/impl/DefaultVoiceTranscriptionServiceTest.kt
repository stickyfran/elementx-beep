/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.voicetranscription.api.VoiceTranscriptionState
import io.element.android.features.voicetranscription.test.FakeVoiceTranscriptionService
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultVoiceTranscriptionServiceTest {

    @Test
    fun `initial state is Idle`() = runTest {
        val service = FakeVoiceTranscriptionService()
        val flow = service.getTranscriptionState("\$event123")
        assertThat(flow.value).isEqualTo(VoiceTranscriptionState.Idle)
    }

    @Test
    fun `transcribeAudio updates state to Success on success`() = runTest {
        val service = FakeVoiceTranscriptionService()
        service.transcribeResult = Result.success("Hola mundo desde audio")

        val result = service.transcribeAudio(
            roomId = "!room:server.org",
            eventId = "\$event123",
            audioMxcUrl = "mxc://server.org/audio1",
        )

        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isEqualTo("Hola mundo desde audio")

        val state = service.getTranscriptionState("\$event123").value
        assertThat(state).isInstanceOf(VoiceTranscriptionState.Success::class.java)
        val success = state as VoiceTranscriptionState.Success
        assertThat(success.text).isEqualTo("Hola mundo desde audio")
        assertThat(success.isExpanded).isTrue()
    }

    @Test
    fun `transcribeAudio updates state to Success with summary when available`() = runTest {
        val service = FakeVoiceTranscriptionService()
        service.transcribeResult = Result.success("Hola mundo desde audio completo")
        service.summaryToReturn = kotlinx.collections.immutable.persistentListOf("Punto 1", "Punto 2")

        val result = service.transcribeAudio(
            roomId = "!room:server.org",
            eventId = "\$event123",
            audioMxcUrl = "mxc://server.org/audio1",
            durationMs = 45000,
        )

        assertThat(result.isSuccess).isTrue()
        val state = service.getTranscriptionState("\$event123").value
        assertThat(state).isInstanceOf(VoiceTranscriptionState.Success::class.java)
        val success = state as VoiceTranscriptionState.Success
        assertThat(success.text).isEqualTo("Hola mundo desde audio completo")
        assertThat(success.summary).containsExactly("Punto 1", "Punto 2").inOrder()
        assertThat(success.isExpanded).isFalse()
    }

    @Test
    fun `transcribeAudio updates state to Error on failure`() = runTest {
        val service = FakeVoiceTranscriptionService()
        service.transcribeResult = Result.failure(Exception("Error de red"))

        val result = service.transcribeAudio(
            roomId = "!room:server.org",
            eventId = "\$event456",
            audioMxcUrl = "mxc://server.org/audio2",
        )

        assertThat(result.isFailure).isTrue()

        val state = service.getTranscriptionState("\$event456").value
        assertThat(state).isInstanceOf(VoiceTranscriptionState.Error::class.java)
        val error = state as VoiceTranscriptionState.Error
        assertThat(error.message).isEqualTo("Error de red")
    }

    @Test
    fun `toggleExpanded toggles between expanded and collapsed`() = runTest {
        val service = FakeVoiceTranscriptionService()
        service.transcribeResult = Result.success("Texto transcrito")

        service.transcribeAudio("!room:server.org", "\$event789", "mxc://server.org/audio3")

        val successState = service.getTranscriptionState("\$event789").value as VoiceTranscriptionState.Success
        assertThat(successState.isExpanded).isTrue()

        service.toggleExpanded("\$event789")
        val collapsedState = service.getTranscriptionState("\$event789").value as VoiceTranscriptionState.Success
        assertThat(collapsedState.isExpanded).isFalse()

        service.toggleExpanded("\$event789")
        val expandedAgain = service.getTranscriptionState("\$event789").value as VoiceTranscriptionState.Success
        assertThat(expandedAgain.isExpanded).isTrue()
    }
}
