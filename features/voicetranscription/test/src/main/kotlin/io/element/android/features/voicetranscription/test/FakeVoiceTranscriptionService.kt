/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.test

import io.element.android.features.voicetranscription.api.VoiceTranscriptionService
import io.element.android.features.voicetranscription.api.VoiceTranscriptionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeVoiceTranscriptionService : VoiceTranscriptionService {
    private val states = mutableMapOf<String, MutableStateFlow<VoiceTranscriptionState>>()

    var transcribeResult: Result<String> = Result.success("Fake transcription")

    var summaryToReturn: kotlinx.collections.immutable.ImmutableList<String>? = null

    override fun getTranscriptionState(eventId: String): StateFlow<VoiceTranscriptionState> {
        return states.getOrPut(eventId) {
            MutableStateFlow(VoiceTranscriptionState.Idle)
        }.asStateFlow()
    }

    override fun getCachedTranscription(eventId: String): String? {
        val current = states[eventId]?.value
        return if (current is VoiceTranscriptionState.Success) current.text else null
    }

    override suspend fun transcribeAudio(
        roomId: String,
        eventId: String,
        audioMxcUrl: String,
        durationMs: Long?,
        force: Boolean,
    ): Result<String> {
        val flow = states.getOrPut(eventId) { MutableStateFlow(VoiceTranscriptionState.Idle) }
        flow.value = VoiceTranscriptionState.Loading
        return transcribeResult.onSuccess {
            flow.value = VoiceTranscriptionState.Success(
                text = it,
                summary = summaryToReturn,
                isExpanded = summaryToReturn.isNullOrEmpty(),
            )
        }.onFailure {
            flow.value = VoiceTranscriptionState.Error(
                message = it.message ?: "Error",
            )
        }
    }

    override fun toggleExpanded(eventId: String) {
        val flow = states[eventId] ?: return
        val current = flow.value
        if (current is VoiceTranscriptionState.Success) {
            flow.value = current.copy(isExpanded = !current.isExpanded)
        }
    }
}
