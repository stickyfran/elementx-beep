/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer

import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ProduceStateScope
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import io.element.android.features.contentscanner.api.ContentScannerService
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.extensions.mapCatchingExceptions
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.core.mimetype.MimeTypes.ensureDefaultSubtype
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeAudio
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaFile
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.mxc.isMxcUrl
import io.element.android.libraries.matrix.api.mxc.removeMxcPrefix
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationState
import io.element.android.libraries.matrix.ui.media.contentvalidation.DefaultContentValidationState
import io.element.android.libraries.matrix.ui.media.contentvalidation.EventContentValidationCache
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint.MediaViewerMode
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.api.local.LocalMediaFactory
import io.element.android.libraries.mediaviewer.impl.datasource.MediaGalleryDataSource
import io.element.android.libraries.mediaviewer.impl.gallery.MediaGalleryMode
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.libraries.mediaviewer.impl.model.eventId
import io.element.android.libraries.mediaviewer.impl.model.mediaInfo
import io.element.android.libraries.mediaviewer.impl.model.mediaSource
import io.element.android.libraries.mediaviewer.impl.model.thumbnailSource
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

data class StreamingCredentials(
    val homeserverUrl: String,
    val accessToken: String,
)

class MediaViewerDataSource(
    mode: MediaViewerMode,
    coroutineScope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val galleryDataSource: MediaGalleryDataSource,
    private val mediaLoader: MatrixMediaLoader,
    private val localMediaFactory: LocalMediaFactory,
    systemClock: SystemClock,
    private val pagerKeysHandler: PagerKeysHandler,
    private val contentScannerService: ContentScannerService,
    private val contentValidationCache: EventContentValidationCache,
    private val streamingCredentialsProvider: (suspend () -> StreamingCredentials?)? = null,
) {
    // List of media files that are currently being loaded
    private val mediaFiles: ConcurrentHashMap<MediaSource, MediaFile> = ConcurrentHashMap()

    private val galleryMode = when (mode) {
        is MediaViewerMode.TimelineImagesAndVideos -> MediaGalleryMode.Images
        is MediaViewerMode.TimelineFilesAndAudios -> MediaGalleryMode.Files
        MediaViewerMode.EventGallery -> MediaGalleryMode.Images
    }

    // Map of sourceUrl to local media state
    private val localMediaStates: MutableMap<String, MutableState<AsyncData<LocalMedia>>> =
        mutableMapOf()

    private val mediaValidationState: MutableMap<String, ContentValidationState> =
        mutableMapOf()

    private val streamingCredentials = mutableStateOf<StreamingCredentials?>(null)
    private val streamingFailedUrls = mutableStateMapOf<String, Boolean>()
    private val streamingMediaStates: MutableMap<String, State<StreamingMediaSource?>> = mutableMapOf()

    fun setup(coroutineScope: CoroutineScope) {
        galleryDataSource.start(coroutineScope)
        val provider = streamingCredentialsProvider
        if (provider != null) {
            coroutineScope.launch {
                val credentials = withContext(dispatcher) {
                    runCatchingExceptions { provider() }.getOrNull()
                }
                if (credentials != null) {
                    streamingCredentials.value = credentials
                }
            }
        }
    }

    fun dispose() {
        Timber.d("Disposing MediaViewerDataSource, closing ${mediaFiles.size} media files")
        mediaFiles.values.forEach { it.close() }
        mediaFiles.clear()
        localMediaStates.clear()
        streamingMediaStates.clear()
        streamingFailedUrls.clear()
    }

    /**
     * Helper function to translate the [dataFlow] result to a Compose [State] that can be observed in the UI.
     */
    @Composable
    fun produceState(
        producer: suspend ProduceStateScope<ImmutableList<MediaViewerPageData>>.(StateFlow<ImmutableList<MediaViewerPageData>>) -> Unit
    ): State<ImmutableList<MediaViewerPageData>> {
        val latestProducer by rememberUpdatedState(producer)
        return produceState(initialValue = initialData()) {
            latestProducer(dataFlow)
        }
    }

    /**
     * Find the index of the page corresponding to the given eventId, or null if not found.
     */
    fun findEventIndex(eventId: EventId?, mediaSource: MediaSource? = null): Int? {
        if (eventId == null) return null
        return dataFlow.value.indexOfFirst {
            val pageData = it as? MediaViewerPageData.MediaViewerData
            pageData?.eventId == eventId && (mediaSource == null || pageData.mediaSource == mediaSource)
        }.takeIf { it >= 0 }
    }

    @VisibleForTesting
    internal val dataFlow: StateFlow<ImmutableList<MediaViewerPageData>> = galleryDataSource.groupedMediaItemsFlow()
        .map { groupedItems ->
            when (groupedItems) {
                AsyncData.Uninitialized,
                is AsyncData.Loading -> {
                    persistentListOf(
                        MediaViewerPageData.Loading(
                            direction = Timeline.PaginationDirection.BACKWARDS,
                            timestamp = systemClock.epochMillis(),
                            pagerKey = Long.MIN_VALUE,
                        )
                    )
                }
                is AsyncData.Failure -> {
                    persistentListOf(
                        MediaViewerPageData.Failure(groupedItems.error),
                    )
                }
                is AsyncData.Success -> {
                    withContext(dispatcher) {
                        val mediaItems = groupedItems.data.getItems(galleryMode)
                        buildMediaViewerPageList(mediaItems)
                    }
                }
            }
        }
        .stateIn(
            scope = CoroutineScope(coroutineScope.coroutineContext + dispatcher),
            started = SharingStarted.Lazily,
            initialValue = initialData(),
        )

    private fun initialData(): ImmutableList<MediaViewerPageData> {
        val initialMediaItems =
            galleryDataSource.getLastData().dataOrNull()?.getItems(galleryMode).orEmpty()
        return buildMediaViewerPageList(initialMediaItems)
    }

    /**
     * Build a list of [MediaViewerPageData] from a list of [MediaItem].
     * In particular, create a mutable state of AsyncData<LocalMedia> for each media item, which
     * will be used to render the downloaded media (see [loadMedia] which will update this value).
     */
    private fun buildMediaViewerPageList(groupedItems: List<MediaItem>) = buildList {
        // Filter out DateSeparator items, we do not need them for the media viewer
        val groupedItemsNoDateSeparator = groupedItems.filterNot { it is MediaItem.DateSeparator }
        pagerKeysHandler.accept(groupedItemsNoDateSeparator)
        groupedItemsNoDateSeparator.forEach { mediaItem ->
            when (mediaItem) {
                is MediaItem.DateSeparator -> Unit
                is MediaItem.Event -> {
                    val mediaSource = mediaItem.mediaSource()
                    val mediaInfo = mediaItem.mediaInfo()
                    val sourceUrl = mediaSource.safeUrl
                    val localMedia = localMediaStates.getOrPut(sourceUrl) {
                        mutableStateOf(AsyncData.Uninitialized)
                    }
                    val validationState = mediaValidationState.getOrPut(sourceUrl) {
                        mediaItem.eventId()?.let { contentValidationCache[it] } ?: DefaultContentValidationState()
                    }
                    val streamingMedia = streamingMediaStates.getOrPut(sourceUrl) {
                        derivedStateOf {
                            val mimeType = mediaInfo.mimeType
                            val canStreamType = mimeType.isMimeTypeVideo() || mimeType.isMimeTypeAudio()
                            if (!canStreamType || mediaSource.json != null || streamingFailedUrls[sourceUrl] == true) {
                                null
                            } else {
                                val credentials = streamingCredentials.value ?: return@derivedStateOf null
                                buildStreamingMediaSource(
                                    credentials = credentials,
                                    mediaSource = mediaSource,
                                    mimeType = mimeType,
                                )
                            }
                        }
                    }
                    add(
                        MediaViewerPageData.MediaViewerData(
                            eventId = mediaItem.eventId(),
                            mediaInfo = mediaInfo,
                            mediaSource = mediaSource,
                            thumbnailSource = mediaItem.thumbnailSource(),
                            downloadedMedia = localMedia,
                            pagerKey = pagerKeysHandler.getKey(mediaItem),
                            validationState = validationState,
                            streamingMedia = streamingMedia,
                        )
                    )
                }
                is MediaItem.LoadingIndicator -> add(
                    MediaViewerPageData.Loading(
                        direction = mediaItem.direction,
                        timestamp = mediaItem.timestamp,
                        pagerKey = pagerKeysHandler.getKey(mediaItem),
                    )
                )
            }
        }
    }.toImmutableList()

    private fun buildStreamingMediaSource(
        credentials: StreamingCredentials,
        mediaSource: MediaSource,
        mimeType: String,
    ): StreamingMediaSource? {
        if (!mediaSource.safeUrl.isMxcUrl()) return null
        val withoutScheme = mediaSource.safeUrl.removeMxcPrefix()
        val slashIndex = withoutScheme.indexOf('/')
        if (slashIndex <= 0 || slashIndex >= withoutScheme.lastIndex) return null
        val serverName = withoutScheme.substring(0, slashIndex)
        val mediaId = withoutScheme.substring(slashIndex + 1).substringBefore('?')
        if (serverName.isBlank() || mediaId.isBlank()) return null
        val baseUrl = credentials.homeserverUrl.trimEnd('/')
        val url = "$baseUrl/_matrix/client/v1/media/download/${Uri.encode(serverName)}/${Uri.encode(mediaId)}"
        return StreamingMediaSource(
            url = url,
            accessToken = credentials.accessToken.takeIf { it.isNotBlank() },
            cacheKey = mediaSource.safeUrl,
            mimeType = mimeType.takeIf { it.isNotBlank() && it != MimeTypes.OctetStream }?.ensureDefaultSubtype(),
        )
    }

    suspend fun fallbackToDownload(data: MediaViewerPageData.MediaViewerData) {
        val sourceUrl = data.mediaSource.safeUrl
        if (streamingFailedUrls[sourceUrl] == true) return
        Timber.w("Streaming failed for ${data.eventId}, falling back to full download")
        streamingFailedUrls[sourceUrl] = true
        loadMedia(data)
    }

    fun clearLoadingError(data: MediaViewerPageData.MediaViewerData) {
        localMediaStates[data.mediaSource.safeUrl]?.value = AsyncData.Uninitialized
    }

    suspend fun loadMore(direction: Timeline.PaginationDirection) {
        if (galleryDataSource.isReady) {
            galleryDataSource.loadMore(direction)
        }
    }

    suspend fun loadMedia(data: MediaViewerPageData.MediaViewerData) {
        val currentState = localMediaStates[data.mediaSource.safeUrl]?.value
        // If the media is already loading or has been loaded successfully, do nothing
        if (currentState?.isLoading() == true || currentState?.isSuccess() == true) {
            return
        }

        Timber.d("loadMedia for ${data.eventId}")
        val localMediaState = localMediaStates.getOrPut(data.mediaSource.safeUrl) {
            mutableStateOf(AsyncData.Uninitialized)
        }
        localMediaState.value = AsyncData.Loading()
        mediaLoader
            .downloadMediaFile(
                source = data.mediaSource,
                mimeType = data.mediaInfo.mimeType,
                filename = data.mediaInfo.filename
            )
            .onSuccess { mediaFile ->
                mediaFiles[data.mediaSource] = mediaFile
            }
            .mapCatchingExceptions { mediaFile ->
                localMediaFactory.createFromMediaFile(
                    mediaFile = mediaFile,
                    mediaInfo = data.mediaInfo
                )
            }
            .onSuccess {
                localMediaState.value = AsyncData.Success(it)
            }
            .onFailure {
                localMediaState.value = AsyncData.Failure(it)
            }
    }

    fun validateMedia(mediaSource: MediaSource, thumbnailMediaSource: MediaSource?) {
        val validationState = mediaValidationState[mediaSource.safeUrl] ?: return
        val currentState = validationState.getCurrentOverallState()

        if (currentState.isLoading() || currentState.isValid()) {
            return
        }

        contentScannerService.scan(listOfNotNull(mediaSource, thumbnailMediaSource), validationState)
    }

    fun cancelLoadingMedia(data: MediaViewerPageData.MediaViewerData) {
        if (localMediaStates[data.mediaSource.safeUrl]?.value?.isLoading() == true) {
            Timber.d("cancelLoadingMedia for ${data.eventId}")
            mediaFiles.remove(data.mediaSource)?.close()
            localMediaStates[data.mediaSource.safeUrl]?.value = AsyncData.Uninitialized
        }
    }
}
