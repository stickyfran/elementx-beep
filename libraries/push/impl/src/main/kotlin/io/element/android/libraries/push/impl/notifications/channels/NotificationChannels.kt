/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications.channels

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioAttributes.USAGE_NOTIFICATION
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationChannelGroupCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import io.element.android.appconfig.NotificationConfig
import io.element.android.features.beeperbridge.api.BeeperLabel
import io.element.android.features.enterprise.api.EnterpriseService
import io.element.android.libraries.androidutils.system.startNotificationChannelSettingsIntent
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.NotificationSound
import io.element.android.libraries.preferences.api.store.NotificationSoundChannelConfig
import io.element.android.libraries.push.api.notifications.NotificationChannelConstants
import io.element.android.libraries.push.api.notifications.NotificationChannelService
import io.element.android.libraries.push.api.notifications.NotificationSoundUpdater
import io.element.android.libraries.push.impl.R
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import dev.zacsweers.metro.Inject
import java.util.concurrent.ConcurrentHashMap

/* ==========================================================================================
 * IDs for channels & channel groups
 * ========================================================================================== */
internal const val SILENT_NOTIFICATION_CHANNEL_ID = NotificationChannelConstants.SILENT_CHANNEL_ID
internal const val NOISY_NOTIFICATION_CHANNEL_ID_BASE = NotificationChannelConstants.DIRECT_MESSAGES_CHANNEL_ID_BASE
internal const val GROUPS_NOTIFICATION_CHANNEL_ID_BASE = NotificationChannelConstants.GROUPS_CHANNEL_ID_BASE
internal const val CALL_NOTIFICATION_CHANNEL_ID = NotificationChannelConstants.CALL_NOTIFICATION_CHANNEL_ID
internal const val RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE = NotificationChannelConstants.RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE
internal const val CHANNEL_GROUP_GENERAL = NotificationChannelConstants.CHANNEL_GROUP_GENERAL
internal const val CHANNEL_GROUP_LABELS = NotificationChannelConstants.CHANNEL_GROUP_LABELS
internal const val LABEL_CHANNEL_PREFIX = NotificationChannelConstants.LABEL_CHANNEL_PREFIX

private fun versionedChannelId(base: String, version: Int): String =
    if (version <= 0) base else "${base}_v$version"

internal fun noisyNotificationChannelId(version: Int): String =
    versionedChannelId(NOISY_NOTIFICATION_CHANNEL_ID_BASE, version)

internal fun ringingCallNotificationChannelId(version: Int): String =
    versionedChannelId(RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE, version)

/**
 * on devices >= android O, we need to define a channel for each notifications.
 *
 * Extends [NotificationSoundUpdater] and [NotificationChannelService].
 */
interface NotificationChannels : NotificationSoundUpdater, NotificationChannelService {
    /**
     * Get the channel for incoming call.
     * @param ring true if the device should ring when receiving the call.
     */
    fun getChannelForIncomingCall(ring: Boolean): String

    /**
     * Get the channel for messages.
     * @param sessionId the session the message belongs to.
     * @param noisy true if the notification should have sound and vibration.
     */
    fun getChannelIdForMessage(sessionId: SessionId, noisy: Boolean): String

    /**
     * Resolves the appropriate channel for a room message based on DM status, labels, and noise.
     */
    fun getChannelIdForRoom(
        sessionId: SessionId,
        roomId: RoomId,
        isDm: Boolean,
        noisy: Boolean,
    ): String

    /**
     * Get the channel for test notifications.
     */
    fun getChannelIdForTest(): String

    fun getSilentChannelId(): String = SILENT_NOTIFICATION_CHANNEL_ID

    fun syncLabelChannels(labels: List<BeeperLabel>)
}

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.O)
private fun supportNotificationChannels() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<NotificationChannels>())
@ContributesBinding(AppScope::class, binding = binding<NotificationSoundUpdater>())
@ContributesBinding(AppScope::class, binding = binding<NotificationChannelService>())
class DefaultNotificationChannels @Inject constructor(
    private val notificationManager: NotificationManagerCompat,
    private val stringProvider: StringProvider,
    @ApplicationContext
    private val context: Context,
    private val enterpriseService: EnterpriseService,
    private val appPreferencesStore: AppPreferencesStore,
    @AppCoroutineScope
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default),
) : NotificationChannels, NotificationChannelService {
    @Volatile private var currentNoisyChannelId: String = NOISY_NOTIFICATION_CHANNEL_ID_BASE
    @Volatile private var currentGroupsChannelId: String = GROUPS_NOTIFICATION_CHANNEL_ID_BASE
    @Volatile private var currentRingingCallChannelId: String = RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE
    @Volatile private var cachedMessageSound: NotificationSound = NotificationSound.SystemDefault

    @Volatile private var roomToLabels: Map<String, List<String>> = emptyMap()
    private val activeLabelChannelIds = ConcurrentHashMap.newKeySet<String>()
    private val createdLabelTitles = ConcurrentHashMap<String, String>()
    @Volatile private var preferredLabelChannels: Map<String, String> = emptyMap()

    // Serializes concurrent recreate* calls; readers stay lock-free via @Volatile on the id fields.
    private val recreateLock = Any()

    init {
        appPreferencesStore.getRoomPreferredLabelChannelsFlow()
            .distinctUntilChanged()
            .onEach { map ->
                preferredLabelChannels = map
            }
            .launchIn(coroutineScope)

        createNotificationChannels()
    }

    /**
     * Create notification channels.
     */
    private fun createNotificationChannels() {
        if (!supportNotificationChannels()) {
            return
        }

        val accentColor = NotificationConfig.NOTIFICATION_ACCENT_COLOR

        // Create notification channel groups first
        val generalGroup = NotificationChannelGroupCompat.Builder(CHANNEL_GROUP_GENERAL)
            .setName(stringProvider.getString(CommonStrings.notification_channel_group_general).ifEmpty { "Mensajería general" })
            .build()
        val labelsGroup = NotificationChannelGroupCompat.Builder(CHANNEL_GROUP_LABELS)
            .setName(stringProvider.getString(CommonStrings.notification_channel_group_labels).ifEmpty { "Etiquetas y badges" })
            .build()
        notificationManager.createNotificationChannelGroup(generalGroup)
        notificationManager.createNotificationChannelGroup(labelsGroup)

        // Single-snapshot read with safety timeout; keep this path minimal — extra ContentResolver lookups here would
        // risk a cold-start ANR.
        val config = runCatching {
            runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(2000L) {
                    val initial = appPreferencesStore.getNotificationSoundChannelConfig()
                    // Pre-dialog builds mapped the noisy `SystemDefault` to our bundled message.mp3.
                    // Now `SystemDefault` means Android's system tone, so untouched legacy state would
                    // silently flip sound. Promote it to `ElementDefault` once, gated on version==0 so the
                    // migration is idempotent.
                    if (initial.messageSoundVersion == 0 && initial.messageSound == NotificationSound.SystemDefault) {
                        appPreferencesStore.setMessageSoundAndIncrementVersion(NotificationSound.ElementDefault, title = null)
                        appPreferencesStore.getNotificationSoundChannelConfig()
                    } else {
                        initial
                    }
                }
            }
        }.getOrNull() ?: NotificationSoundChannelConfig(
            messageSound = NotificationSound.SystemDefault,
            messageSoundVersion = 0,
            messageSoundDisplayName = null,
            callRingtone = NotificationSound.SystemDefault,
            callRingtoneVersion = 0,
            callRingtoneDisplayName = null,
        )

        cachedMessageSound = config.messageSound
        currentNoisyChannelId = noisyNotificationChannelId(config.messageSoundVersion)
        currentGroupsChannelId = GROUPS_NOTIFICATION_CHANNEL_ID_BASE
        currentRingingCallChannelId = ringingCallNotificationChannelId(config.callRingtoneVersion)

        // Migration - the noisy channel was deleted and recreated when sound preference was changed (id was DEFAULT_NOISY_NOTIFICATION_CHANNEL_ID_BASE
        // + currentTimeMillis).
        // Starting from this version the channel will not be dynamic
        for (channel in notificationManager.notificationChannels) {
            val channelId = channel.id
            val legacyBaseName = "DEFAULT_NOISY_NOTIFICATION_CHANNEL_ID_BASE"
            if (channelId.startsWith(legacyBaseName)) {
                notificationManager.deleteNotificationChannel(channelId)
            }
        }
        // Migration - Remove deprecated channels
        for (channelId in listOf(
            "DEFAULT_SILENT_NOTIFICATION_CHANNEL_ID",
            "DEFAULT_NOISY_NOTIFICATION_CHANNEL_ID",
            "CALL_NOTIFICATION_CHANNEL_ID",
            "CALL_NOTIFICATION_CHANNEL_ID_V2",
            "LISTEN_FOR_EVENTS_NOTIFICATION_CHANNEL_ID",
        )) {
            notificationManager.getNotificationChannel(channelId)?.let {
                notificationManager.deleteNotificationChannel(channelId)
            }
        }
        // Drop older versioned channels; only the current one remains.
        deleteStaleVersionedChannels(NOISY_NOTIFICATION_CHANNEL_ID_BASE, currentNoisyChannelId)
        deleteStaleVersionedChannels(RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE, currentRingingCallChannelId)

        // Direct messages noisy channel
        val noisySoundUri = resolveNoisySoundUri(config.messageSound)
        grantSoundUriToSystem(noisySoundUri)
        notificationManager.createNotificationChannel(
            buildNoisyChannel(
                channelId = currentNoisyChannelId,
                soundUri = noisySoundUri,
                accentColor = accentColor,
            )
        )

        // Groups notification channel
        notificationManager.createNotificationChannel(
            buildGroupsChannel(
                channelId = currentGroupsChannelId,
                soundUri = noisySoundUri,
                accentColor = accentColor,
            )
        )

        // Low notification importance: shows everywhere, but is not intrusive.
        notificationManager.createNotificationChannel(
            NotificationChannelCompat.Builder(
                SILENT_NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_LOW
            )
                .setName(stringProvider.getString(R.string.notification_channel_silent).ifEmpty { "Silent notifications" })
                .setDescription(stringProvider.getString(R.string.notification_channel_silent))
                .setGroup(CHANNEL_GROUP_GENERAL)
                .setSound(null, null)
                .setLightsEnabled(true)
                .setLightColor(accentColor)
                .build()
        )

        // Register a channel for incoming and in progress call notifications with no ringing
        notificationManager.createNotificationChannel(
            NotificationChannelCompat.Builder(
                CALL_NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_HIGH
            )
                .setName(stringProvider.getString(R.string.notification_channel_call).ifEmpty { "Call" })
                .setDescription(stringProvider.getString(R.string.notification_channel_call))
                .setGroup(CHANNEL_GROUP_GENERAL)
                .setVibrationEnabled(true)
                .setLightsEnabled(true)
                .setLightColor(accentColor)
                .build()
        )

        // Register a channel for incoming call notifications which will ring the device when received
        val ringingSoundUri = resolveRingingSoundUri(config.callRingtone)
        grantSoundUriToSystem(ringingSoundUri)
        notificationManager.createNotificationChannel(
            buildRingingCallChannel(
                channelId = currentRingingCallChannelId,
                soundUri = ringingSoundUri,
                accentColor = accentColor,
            )
        )
    }

    private fun buildNoisyChannel(channelId: String, soundUri: Uri?, accentColor: Int): NotificationChannelCompat {
        val builder = NotificationChannelCompat.Builder(channelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(stringProvider.getString(CommonStrings.notification_channel_direct_messages).ifEmpty { "Direct messages" })
            .setDescription(stringProvider.getString(R.string.notification_channel_noisy))
            .setGroup(CHANNEL_GROUP_GENERAL)
            .setVibrationEnabled(true)
            .setLightsEnabled(true)
            .setLightColor(accentColor)
        if (soundUri != null) {
            builder.setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(USAGE_NOTIFICATION)
                    .build(),
            )
        } else {
            builder.setSound(null, null)
        }
        return builder.build()
    }

    private fun buildGroupsChannel(channelId: String, soundUri: Uri?, accentColor: Int): NotificationChannelCompat {
        val builder = NotificationChannelCompat.Builder(channelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(stringProvider.getString(CommonStrings.notification_channel_group_messages).ifEmpty { "Group messages" })
            .setDescription(stringProvider.getString(CommonStrings.notification_channel_group_messages_description).ifEmpty { "Group notifications" })
            .setGroup(CHANNEL_GROUP_GENERAL)
            .setVibrationEnabled(true)
            .setLightsEnabled(true)
            .setLightColor(accentColor)
        if (soundUri != null) {
            builder.setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(USAGE_NOTIFICATION)
                    .build(),
            )
        } else {
            builder.setSound(null, null)
        }
        return builder.build()
    }

    private fun buildLabelChannel(channelId: String, labelTitle: String, soundUri: Uri?, accentColor: Int): NotificationChannelCompat {
        val builder = NotificationChannelCompat.Builder(channelId, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(labelTitle)
            .setDescription(stringProvider.getString(CommonStrings.notification_channel_label_description, labelTitle))
            .setGroup(CHANNEL_GROUP_LABELS)
            .setVibrationEnabled(true)
            .setLightsEnabled(true)
            .setLightColor(accentColor)
        if (soundUri != null) {
            builder.setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(USAGE_NOTIFICATION)
                    .build(),
            )
        } else {
            builder.setSound(null, null)
        }
        return builder.build()
    }

    private fun buildRingingCallChannel(channelId: String, soundUri: Uri?, accentColor: Int): NotificationChannelCompat {
        val builder = NotificationChannelCompat.Builder(channelId, NotificationManagerCompat.IMPORTANCE_MAX)
            .setName(stringProvider.getString(R.string.notification_channel_ringing_calls).ifEmpty { "Ringing calls" })
            .setDescription(stringProvider.getString(R.string.notification_channel_ringing_calls))
            .setGroup(CHANNEL_GROUP_GENERAL)
            .setVibrationEnabled(true)
            .setLightsEnabled(true)
            .setLightColor(accentColor)
        if (soundUri != null) {
            builder.setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setLegacyStreamType(AudioManager.STREAM_RING)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .build()
            )
        } else {
            builder.setSound(null, null)
        }
        return builder.build()
    }

    private fun resolveNoisySoundUri(sound: NotificationSound): Uri? = when (sound) {
        NotificationSound.Silent -> null
        NotificationSound.SystemDefault -> Settings.System.DEFAULT_NOTIFICATION_URI
        NotificationSound.ElementDefault -> bundledMessageSoundUri()
        NotificationSound.ElementFade -> bundledFadeSoundUri()
        is NotificationSound.Custom -> parseUriOrFallback(sound.uri) { bundledMessageSoundUri() }
    }

    private fun resolveRingingSoundUri(sound: NotificationSound): Uri? = when (sound) {
        NotificationSound.Silent -> null
        NotificationSound.SystemDefault,
        NotificationSound.ElementDefault,
        NotificationSound.ElementFade -> Settings.System.DEFAULT_RINGTONE_URI
        is NotificationSound.Custom -> parseUriOrFallback(sound.uri) { Settings.System.DEFAULT_RINGTONE_URI }
    }

    private fun bundledMessageSoundUri(): Uri =
        "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.message}".toUri()

    private fun bundledFadeSoundUri(): Uri =
        "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.element_fade}".toUri()

    private fun grantSoundUriToSystem(uri: Uri?) {
        if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT) return
        for (pkg in arrayOf("android", "com.android.systemui")) {
            runCatchingExceptions {
                context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.onFailure { Timber.w(it, "grantUriPermission(%s) failed for notification sound", pkg) }
        }
    }

    private inline fun parseUriOrFallback(uriString: String, fallback: () -> Uri): Uri =
        runCatchingExceptions { uriString.toUri() }
            .getOrElse {
                Timber.w("Failed to parse persisted sound URI; falling back to default cause=%s", it::class.simpleName)
                fallback()
            }

    private fun deleteStaleVersionedChannels(baseId: String, currentId: String) {
        if (!supportNotificationChannels()) return
        for (channel in notificationManager.notificationChannels) {
            val id = channel.id
            val isBaseOrVersioned = id == baseId || id.startsWith("${baseId}_v")
            if (isBaseOrVersioned && id != currentId) {
                notificationManager.deleteNotificationChannel(id)
            }
        }
    }

    override fun getChannelForIncomingCall(ring: Boolean): String {
        return if (ring) currentRingingCallChannelId else CALL_NOTIFICATION_CHANNEL_ID
    }

    override fun getChannelIdForMessage(sessionId: SessionId, noisy: Boolean): String {
        return if (noisy) {
            enterpriseService.getNoisyNotificationChannelId(sessionId)
                ?: currentNoisyChannelId
        } else {
            SILENT_NOTIFICATION_CHANNEL_ID
        }
    }

    override fun getChannelIdForRoom(
        sessionId: SessionId,
        roomId: RoomId,
        isDm: Boolean,
        noisy: Boolean,
    ): String {
        if (!noisy) {
            return SILENT_NOTIFICATION_CHANNEL_ID
        }
        val enterpriseChannel = enterpriseService.getNoisyNotificationChannelId(sessionId)
        if (enterpriseChannel != null) {
            return enterpriseChannel
        }

        // Check labels for this room
        val labelIds = roomToLabels[roomId.value]
        if (!labelIds.isNullOrEmpty()) {
            val preferredLabel = preferredLabelChannels[roomId.value]
            val chosenLabelId = if (preferredLabel != null && labelIds.contains(preferredLabel)) {
                preferredLabel
            } else {
                labelIds.first()
            }
            val labelChannelId = "$LABEL_CHANNEL_PREFIX$chosenLabelId"
            if (activeLabelChannelIds.contains(labelChannelId)) {
                return labelChannelId
            }
        }

        return if (isDm) {
            currentNoisyChannelId
        } else {
            currentGroupsChannelId
        }
    }

    override fun getChannelIdForTest(): String = currentNoisyChannelId

    override fun getDirectMessagesChannelId(): String = currentNoisyChannelId

    override fun getGroupMessagesChannelId(): String = currentGroupsChannelId

    override fun getChannelIdForLabel(labelId: String): String = "$LABEL_CHANNEL_PREFIX$labelId"

    override fun openChannelSettings(context: Context, channelId: String) {
        context.startNotificationChannelSettingsIntent(channelId)
    }

    override fun openDirectMessagesChannelSettings(context: Context) {
        openChannelSettings(context, currentNoisyChannelId)
    }

    override fun openGroupMessagesChannelSettings(context: Context) {
        openChannelSettings(context, currentGroupsChannelId)
    }

    override fun syncLabelChannels(labels: List<BeeperLabel>) {
        syncLabelDataChannels(labels.map { io.element.android.libraries.push.api.notifications.ChannelLabelData(it.id, it.title, it.emoji, it.roomIds) })
    }

    override fun syncLabelDataChannels(labels: List<io.element.android.libraries.push.api.notifications.ChannelLabelData>) {
        if (!supportNotificationChannels()) return
        val accentColor = NotificationConfig.NOTIFICATION_ACCENT_COLOR
        val soundUri = resolveNoisySoundUri(cachedMessageSound)
        val newRoomToLabels = HashMap<String, MutableList<String>>()
        val currentLabelIds = HashSet<String>()

        for (label in labels) {
            val channelId = "$LABEL_CHANNEL_PREFIX${label.id}"
            currentLabelIds.add(channelId)
            val title = if (!label.emoji.isNullOrBlank()) "${label.emoji} ${label.title}" else label.title
            if (createdLabelTitles[channelId] != title) {
                val channel = buildLabelChannel(channelId, title, soundUri, accentColor)
                notificationManager.createNotificationChannel(channel)
                createdLabelTitles[channelId] = title
            }
            activeLabelChannelIds.add(channelId)

            for (rId in label.roomIds) {
                newRoomToLabels.getOrPut(rId) { mutableListOf() }.add(label.id)
            }
        }

        roomToLabels = newRoomToLabels

        // Delete channels for labels that no longer exist
        val iterator = activeLabelChannelIds.iterator()
        while (iterator.hasNext()) {
            val existingId = iterator.next()
            if (!currentLabelIds.contains(existingId)) {
                notificationManager.deleteNotificationChannel(existingId)
                createdLabelTitles.remove(existingId)
                iterator.remove()
            }
        }
    }

    override fun recreateNoisyChannel(sound: NotificationSound, version: Int) {
        if (!supportNotificationChannels()) return
        synchronized(recreateLock) {
            val accentColor = NotificationConfig.NOTIFICATION_ACCENT_COLOR
            val newChannelId = noisyNotificationChannelId(version)
            val soundUri = resolveNoisySoundUri(sound)
            grantSoundUriToSystem(soundUri)
            cachedMessageSound = sound
            notificationManager.createNotificationChannel(
                buildNoisyChannel(newChannelId, soundUri, accentColor)
            )
            currentNoisyChannelId = newChannelId
            deleteStaleVersionedChannels(NOISY_NOTIFICATION_CHANNEL_ID_BASE, newChannelId)
        }
    }

    override fun recreateRingingCallChannel(sound: NotificationSound, version: Int) {
        if (!supportNotificationChannels()) return
        synchronized(recreateLock) {
            val accentColor = NotificationConfig.NOTIFICATION_ACCENT_COLOR
            val newChannelId = ringingCallNotificationChannelId(version)
            val soundUri = resolveRingingSoundUri(sound)
            grantSoundUriToSystem(soundUri)
            notificationManager.createNotificationChannel(
                buildRingingCallChannel(newChannelId, soundUri, accentColor)
            )
            currentRingingCallChannelId = newChannelId
            deleteStaleVersionedChannels(RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE, newChannelId)
        }
    }

    override suspend fun readNoisyChannelSound(): NotificationSound? {
        return readChannelSound(
            channelId = currentNoisyChannelId,
            bundledUri = bundledMessageSoundUri(),
            bundledFadeUri = bundledFadeSoundUri(),
            systemDefaultUri = Settings.System.DEFAULT_NOTIFICATION_URI,
        )
    }

    override suspend fun readRingingCallChannelSound(): NotificationSound? {
        return readChannelSound(
            channelId = currentRingingCallChannelId,
            bundledUri = null,
            bundledFadeUri = null,
            systemDefaultUri = Settings.System.DEFAULT_RINGTONE_URI,
        )
    }

    private suspend fun readChannelSound(
        channelId: String,
        bundledUri: Uri?,
        bundledFadeUri: Uri?,
        systemDefaultUri: Uri,
    ): NotificationSound? {
        if (!supportNotificationChannels()) return null
        val channel = withContext(Dispatchers.IO) {
            notificationManager.getNotificationChannel(channelId)
        } ?: return null
        return when (val sound = channel.sound) {
            null -> NotificationSound.Silent
            bundledUri -> NotificationSound.ElementDefault
            bundledFadeUri -> NotificationSound.ElementFade
            systemDefaultUri -> NotificationSound.SystemDefault
            else -> NotificationSound.Custom(sound.toString())
        }
    }
}
