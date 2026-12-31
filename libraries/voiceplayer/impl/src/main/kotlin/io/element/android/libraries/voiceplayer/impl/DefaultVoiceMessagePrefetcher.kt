/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voiceplayer.impl

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.CacheDirectory
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.mxc.MxcTools
import io.element.android.libraries.voiceplayer.api.VoiceMessagePrefetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File

@ContributesBinding(RoomScope::class)
@SingleIn(RoomScope::class)
class DefaultVoiceMessagePrefetcher(
    @CacheDirectory private val cacheDir: File,
    private val mxcTools: MxcTools,
    private val downloadCoordinator: VoiceMessageDownloadCoordinator,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : VoiceMessagePrefetcher {
    override fun prefetch(
        mediaSource: MediaSource,
        mimeType: String?,
        filename: String?,
    ) {
        val relativePath = mxcTools.mxcUri2FilePath(mediaSource.safeUrl) ?: return
        val dest = File("${cacheDir.path}/$CACHE_VOICE_SUBDIR/$relativePath")
        if (dest.exists()) return
        sessionCoroutineScope.launch {
            downloadCoordinator.getOrDownload(
                dest = dest,
                mediaSource = mediaSource,
                mimeType = mimeType,
                filename = filename,
                isPrefetch = true,
            ).onFailure {
                Timber.d(it, "Voice message prefetch failed")
            }
        }
    }
}
