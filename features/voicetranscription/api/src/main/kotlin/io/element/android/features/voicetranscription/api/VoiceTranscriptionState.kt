/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.api

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

enum class TranscriptionError {
    OFFLINE,
    SERVER_UNREACHABLE,
    AUDIO_UNAVAILABLE,
    RATE_LIMITED,
    TIMEOUT,
    UPSTREAM_ERROR,
    UNKNOWN,
}

@Immutable
sealed interface VoiceTranscriptionState {
    data object Idle : VoiceTranscriptionState
    data object Loading : VoiceTranscriptionState
    data class Success(
        val text: String,
        val summary: ImmutableList<String>? = null,
        val isExpanded: Boolean = true,
    ) : VoiceTranscriptionState
    data class Error(
        val message: String = "",
        val error: TranscriptionError = TranscriptionError.UNKNOWN,
        val canRetry: Boolean = true,
    ) : VoiceTranscriptionState
}
