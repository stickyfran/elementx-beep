/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.api

import androidx.compose.runtime.staticCompositionLocalOf
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.StateFlow

interface VoiceTranscriptionService {
    fun getTranscriptionState(eventId: String): StateFlow<VoiceTranscriptionState>
    fun getCachedTranscription(eventId: String): String?
    suspend fun transcribeAudio(
        roomId: String,
        eventId: String,
        audioMxcUrl: String,
        durationMs: Long? = null,
        force: Boolean = false,
    ): Result<String>
    fun toggleExpanded(eventId: String)
}

interface VoiceTranscriptionServiceFactory {
    fun get(sessionId: SessionId): VoiceTranscriptionService
}

val LocalVoiceTranscriptionService = staticCompositionLocalOf<VoiceTranscriptionService?> { null }
val LocalAutoTranscribeVoiceNotes = staticCompositionLocalOf { false }
