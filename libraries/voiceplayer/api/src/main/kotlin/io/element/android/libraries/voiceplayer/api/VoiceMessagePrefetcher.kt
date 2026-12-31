/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voiceplayer.api

import io.element.android.libraries.matrix.api.media.MediaSource

/**
 * Prefetches voice message files into the local voice cache ahead of user playback.
 */
fun interface VoiceMessagePrefetcher {
    fun prefetch(
        mediaSource: MediaSource,
        mimeType: String?,
        filename: String?,
    )
}

object NoopVoiceMessagePrefetcher : VoiceMessagePrefetcher {
    override fun prefetch(
        mediaSource: MediaSource,
        mimeType: String?,
        filename: String?,
    ) = Unit
}
