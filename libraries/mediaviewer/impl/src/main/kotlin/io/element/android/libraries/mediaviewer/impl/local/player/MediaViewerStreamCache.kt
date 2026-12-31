/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import java.io.File

@OptIn(UnstableApi::class)
internal object MediaViewerStreamCache {
    private const val CACHE_DIR_NAME = "media3_viewer_cache"
    private const val MAX_CACHE_BYTES = 250L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MIN_BUFFER_MS = 10_000
    private const val MAX_BUFFER_MS = 30_000
    private const val BUFFER_FOR_PLAYBACK_MS = 500
    private const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 1_000

    @Volatile
    private var cacheInstance: SimpleCache? = null

    fun getCache(context: Context): SimpleCache {
        return cacheInstance ?: synchronized(this) {
            cacheInstance ?: SimpleCache(
                File(context.applicationContext.cacheDir, CACHE_DIR_NAME),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                StandaloneDatabaseProvider(context.applicationContext),
            ).also { cacheInstance = it }
        }
    }

    fun buildDataSourceFactory(
        context: Context,
        authTokenProvider: () -> String?,
    ): DataSource.Factory {
        val httpFactory = DataSource.Factory {
            val dataSource = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
                .setReadTimeoutMs(READ_TIMEOUT_MS)
                .createDataSource()
            val token = authTokenProvider()
            if (!token.isNullOrBlank()) {
                dataSource.setRequestProperty("Authorization", "Bearer $token")
            }
            dataSource
        }
        val cacheFactory = CacheDataSource.Factory()
            .setCache(getCache(context))
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DefaultDataSource.Factory(context.applicationContext, cacheFactory)
    }

    fun buildFastLoadControl(): LoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }
}
