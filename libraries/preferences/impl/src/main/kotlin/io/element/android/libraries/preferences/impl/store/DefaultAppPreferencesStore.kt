/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.impl.store

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.core.meta.BuildType
import io.element.android.libraries.matrix.api.media.MediaPreviewValue
import io.element.android.libraries.matrix.api.tracing.LogLevel
import io.element.android.libraries.matrix.api.tracing.TraceLogPack
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.MessageTextSize
import io.element.android.libraries.preferences.api.store.NotificationSound
import io.element.android.libraries.preferences.api.store.NotificationSound.Companion.toStored
import io.element.android.libraries.preferences.api.store.NotificationSoundChannelConfig
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val developerModeKey = booleanPreferencesKey("developerMode")
private val customElementCallBaseUrlKey = stringPreferencesKey("elementCallBaseUrl")
private val themeKey = stringPreferencesKey("theme")
private val messageTextSizeKey = intPreferencesKey("messageTextSize")
private val hideInviteAvatarsKey = booleanPreferencesKey("hideInviteAvatars")
private val otherAccountsExpandedKey = booleanPreferencesKey("otherAccountsExpanded")
private val timelineMediaPreviewValueKey = stringPreferencesKey("timelineMediaPreviewValue")
private val liveLocationMinimumDistanceUpdateKey = intPreferencesKey("liveLocationMinimumDistanceUpdate")
private val logLevelKey = stringPreferencesKey("logLevel")
private val traceLogPacksKey = stringPreferencesKey("traceLogPacks")
private val homeserverHistoryKey = stringPreferencesKey("homeserverHistory")
private val messageSoundUriKey = stringPreferencesKey("notificationMessageSoundUri")
private val messageSoundChannelVersionKey = intPreferencesKey("notificationMessageSoundChannelVersion")
private val messageSoundDisplayNameKey = stringPreferencesKey("notificationMessageSoundDisplayName")
private val callRingtoneUriKey = stringPreferencesKey("notificationCallRingtoneUri")
private val callRingtoneChannelVersionKey = intPreferencesKey("notificationCallRingtoneChannelVersion")
private val callRingtoneDisplayNameKey = stringPreferencesKey("notificationCallRingtoneDisplayName")
private val groupNotificationCooldownMinutesKey = intPreferencesKey("groupNotificationCooldownMinutes")
private val roomCooldownExemptionsKey = stringSetPreferencesKey("roomCooldownExemptions")
private val roomPreferredLabelChannelsKey = stringPreferencesKey("roomPreferredLabelChannels")
private val chatListDensityKey = stringPreferencesKey("chatListDensity")
private val networkAvatarBorderEnabledKey = booleanPreferencesKey("networkAvatarBorderEnabled")
private val networkAvatarBorderStyleKey = stringPreferencesKey("networkAvatarBorderStyle")
private val networkAvatarBorderUnderlineKey = booleanPreferencesKey("networkAvatarBorderUnderline")
private val unifiedAvatarsLayoutKey = stringPreferencesKey("unifiedAvatarsLayout")
private val networkBadgeDotEnabledKey = booleanPreferencesKey("networkBadgeDotEnabled")
private val customAppearanceJsonKey = stringPreferencesKey("customAppearanceJson")
private val minimalistChatHeaderEnabledKey = booleanPreferencesKey("minimalistChatHeaderEnabled")

// URLs never contain a newline, so it is a safe delimiter to persist an ordered list in a single String.
private const val HOMESERVER_HISTORY_DELIMITER = "\n"
private const val MAX_HOMESERVER_HISTORY_SIZE = 20

@ContributesBinding(AppScope::class)
class DefaultAppPreferencesStore(
    private val buildMeta: BuildMeta,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) : AppPreferencesStore {
    private val store = preferenceDataStoreFactory.create("elementx_preferences")

    override suspend fun setDeveloperModeEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[developerModeKey] = enabled
        }
    }

    override fun isDeveloperModeEnabledFlow(): Flow<Boolean> {
        return store.data.map { prefs ->
            // disabled by default on release and nightly, enabled by default on debug
            prefs[developerModeKey] ?: (buildMeta.buildType == BuildType.DEBUG)
        }
    }

    override suspend fun setCustomElementCallBaseUrl(string: String?) {
        store.edit { prefs ->
            if (string != null) {
                prefs[customElementCallBaseUrlKey] = string
            } else {
                prefs.remove(customElementCallBaseUrlKey)
            }
        }
    }

    override fun getCustomElementCallBaseUrlFlow(): Flow<String?> {
        return store.data.map { prefs ->
            prefs[customElementCallBaseUrlKey]
        }
    }

    override suspend fun setTheme(theme: String) {
        store.edit { prefs ->
            prefs[themeKey] = theme
        }
    }

    override fun getThemeFlow(): Flow<String?> {
        return store.data.map { prefs ->
            prefs[themeKey]
        }
    }

    override suspend fun setMessageTextSize(sizeSp: Int) {
        store.edit { prefs ->
            prefs[messageTextSizeKey] = sizeSp.coerceIn(MessageTextSize.range)
        }
    }

    override fun getMessageTextSizeFlow(): Flow<Int> {
        return store.data.map { prefs ->
            // Coerce on read too, so a value written by another version still lands in a size we can render.
            prefs[messageTextSizeKey]?.coerceIn(MessageTextSize.range) ?: MessageTextSize.DEFAULT
        }
    }

    override suspend fun setOtherAccountsExpanded(expanded: Boolean) {
        store.edit { prefs ->
            prefs[otherAccountsExpandedKey] = expanded
        }
    }

    override fun isOtherAccountsExpandedFlow(): Flow<Boolean> {
        return store.data.map { prefs ->
            prefs[otherAccountsExpandedKey] ?: true
        }
    }

    override suspend fun setLiveLocationMinimumDistanceInMetersUpdate(value: Int) {
        store.edit { prefs ->
            prefs[liveLocationMinimumDistanceUpdateKey] = value
        }
    }

    override fun getLiveLocationMinimumDistanceInMetersUpdateFlow(): Flow<Int> {
        return store.data.map { prefs ->
            prefs[liveLocationMinimumDistanceUpdateKey] ?: 10
        }
    }

    @Deprecated("Use MediaPreviewService instead. Kept only for migration.")
    override fun getHideInviteAvatarsFlow(): Flow<Boolean?> {
        return store.data.map { prefs ->
            prefs[hideInviteAvatarsKey]
        }
    }

    @Deprecated("Use MediaPreviewService instead. Kept only for migration.")
    override suspend fun setHideInviteAvatars(hide: Boolean?) {
        store.edit { prefs ->
            if (hide != null) {
                prefs[hideInviteAvatarsKey] = hide
            } else {
                prefs.remove(hideInviteAvatarsKey)
            }
        }
    }

    @Deprecated("Use MediaPreviewService instead. Kept only for migration.")
    override suspend fun setTimelineMediaPreviewValue(mediaPreviewValue: MediaPreviewValue?) {
        store.edit { prefs ->
            if (mediaPreviewValue != null) {
                prefs[timelineMediaPreviewValueKey] = mediaPreviewValue.name
            } else {
                prefs.remove(timelineMediaPreviewValueKey)
            }
        }
    }

    @Deprecated("Use MediaPreviewService instead. Kept only for migration.")
    override fun getTimelineMediaPreviewValueFlow(): Flow<MediaPreviewValue?> {
        return store.data.map { prefs ->
            prefs[timelineMediaPreviewValueKey]?.let { MediaPreviewValue.valueOf(it) }
        }
    }

    override suspend fun setTracingLogLevel(logLevel: LogLevel) {
        store.edit { prefs ->
            prefs[logLevelKey] = logLevel.name
        }
    }

    override fun getTracingLogLevelFlow(): Flow<LogLevel> {
        return store.data.map { prefs ->
            prefs[logLevelKey]?.let { LogLevel.valueOf(it) } ?: buildMeta.defaultLogLevel()
        }
    }

    override suspend fun setTracingLogPacks(targets: Set<TraceLogPack>) {
        val value = targets.joinToString(",") { it.key }
        store.edit { prefs ->
            prefs[traceLogPacksKey] = value
        }
    }

    override fun getTracingLogPacksFlow(): Flow<Set<TraceLogPack>> {
        return store.data.map { prefs ->
            prefs[traceLogPacksKey]
                ?.split(",")
                ?.mapNotNull { value -> TraceLogPack.entries.find { it.key == value } }
                ?.toSet()
                .orEmpty()
        }
    }

    override fun getHomeserverHistoryFlow(): Flow<List<String>> {
        return store.data.map { prefs -> prefs.readHomeserverHistory() }
    }

    override suspend fun addHomeserverToHistory(url: String) {
        val normalized = url.trim().lowercase()
        if (normalized.isEmpty()) return
        store.edit { prefs ->
            val updated = (listOf(normalized) + prefs.readHomeserverHistory().filter { it != normalized })
                .take(MAX_HOMESERVER_HISTORY_SIZE)
            prefs[homeserverHistoryKey] = updated.joinToString(HOMESERVER_HISTORY_DELIMITER)
        }
    }

    override fun getMessageSoundFlow(): Flow<NotificationSound> {
        return store.data.map { prefs -> NotificationSound.fromStored(prefs[messageSoundUriKey]) }
    }

    override suspend fun setMessageSoundAndIncrementVersion(sound: NotificationSound, title: String?): Int {
        var newVersion = 0
        store.edit { prefs ->
            val stored = sound.toStored()
            if (stored != null) {
                prefs[messageSoundUriKey] = stored
            } else {
                prefs.remove(messageSoundUriKey)
            }
            // Clear title on non-Custom so the picker doesn't show a stale label after a revert.
            if (sound is NotificationSound.Custom && !title.isNullOrBlank()) {
                prefs[messageSoundDisplayNameKey] = title
            } else {
                prefs.remove(messageSoundDisplayNameKey)
            }
            newVersion = (prefs[messageSoundChannelVersionKey] ?: 0) + 1
            prefs[messageSoundChannelVersionKey] = newVersion
        }
        return newVersion
    }

    override fun getMessageSoundDisplayNameFlow(): Flow<String?> {
        return store.data.map { prefs -> prefs[messageSoundDisplayNameKey] }
    }

    override fun getCallRingtoneFlow(): Flow<NotificationSound> {
        return store.data.map { prefs -> NotificationSound.fromStored(prefs[callRingtoneUriKey]) }
    }

    override suspend fun setCallRingtoneAndIncrementVersion(sound: NotificationSound, title: String?): Int {
        var newVersion = 0
        store.edit { prefs ->
            val stored = sound.toStored()
            if (stored != null) {
                prefs[callRingtoneUriKey] = stored
            } else {
                prefs.remove(callRingtoneUriKey)
            }
            if (sound is NotificationSound.Custom && !title.isNullOrBlank()) {
                prefs[callRingtoneDisplayNameKey] = title
            } else {
                prefs.remove(callRingtoneDisplayNameKey)
            }
            newVersion = (prefs[callRingtoneChannelVersionKey] ?: 0) + 1
            prefs[callRingtoneChannelVersionKey] = newVersion
        }
        return newVersion
    }

    override fun getCallRingtoneDisplayNameFlow(): Flow<String?> {
        return store.data.map { prefs -> prefs[callRingtoneDisplayNameKey] }
    }

    override suspend fun getNotificationSoundChannelConfig(): NotificationSoundChannelConfig {
        val prefs = store.data.first()
        return NotificationSoundChannelConfig(
            messageSound = NotificationSound.fromStored(prefs[messageSoundUriKey]),
            messageSoundVersion = prefs[messageSoundChannelVersionKey] ?: 0,
            messageSoundDisplayName = prefs[messageSoundDisplayNameKey],
            callRingtone = NotificationSound.fromStored(prefs[callRingtoneUriKey]),
            callRingtoneVersion = prefs[callRingtoneChannelVersionKey] ?: 0,
            callRingtoneDisplayName = prefs[callRingtoneDisplayNameKey],
        )
    }

    override fun getGroupNotificationCooldownMinutesFlow(): Flow<Int> {
        return store.data.map { prefs -> prefs[groupNotificationCooldownMinutesKey] ?: 0 }.distinctUntilChanged()
    }

    override suspend fun setGroupNotificationCooldownMinutes(minutes: Int) {
        store.edit { prefs -> prefs[groupNotificationCooldownMinutesKey] = minutes }
    }

    override fun getRoomCooldownExemptionsFlow(): Flow<Set<String>> {
        return store.data.map { prefs -> prefs[roomCooldownExemptionsKey] ?: emptySet() }.distinctUntilChanged()
    }

    override suspend fun setRoomCooldownExempt(roomId: String, exempt: Boolean) {
        store.edit { prefs ->
            val current = prefs[roomCooldownExemptionsKey]?.toMutableSet() ?: mutableSetOf()
            if (exempt) {
                current.add(roomId)
            } else {
                current.remove(roomId)
            }
            prefs[roomCooldownExemptionsKey] = current
        }
    }

    override fun getRoomPreferredLabelChannelsFlow(): Flow<Map<String, String>> {
        return store.data.map { prefs ->
            prefs[roomPreferredLabelChannelsKey] ?: ""
        }.distinctUntilChanged()
        .map { raw ->
            if (raw.isEmpty()) {
                emptyMap()
            } else {
                raw.lines()
                    .filter { it.contains('=') }
                    .associate {
                        val parts = it.split('=', limit = 2)
                        parts[0] to parts[1]
                    }
            }
        }
    }

    override suspend fun setRoomPreferredLabelChannel(roomId: String, labelId: String) {
        store.edit { prefs ->
            val current = prefs[roomPreferredLabelChannelsKey]?.lines()
                ?.filter { it.contains('=') }
                ?.associate {
                    val parts = it.split('=', limit = 2)
                    parts[0] to parts[1]
                }?.toMutableMap() ?: mutableMapOf()
            current[roomId] = labelId
            prefs[roomPreferredLabelChannelsKey] = current.entries.joinToString("\n") { "${it.key}=${it.value}" }
        }
    }

    override fun getChatListDensityFlow(): Flow<String> {
        return store.data.map { prefs -> prefs[chatListDensityKey] ?: "compact" }.distinctUntilChanged()
    }

    override suspend fun setChatListDensity(density: String) {
        store.edit { prefs -> prefs[chatListDensityKey] = density }
    }

    override fun isNetworkAvatarBorderEnabledFlow(): Flow<Boolean> {
        return store.data.map { prefs -> prefs[networkAvatarBorderEnabledKey] ?: false }.distinctUntilChanged()
    }

    override suspend fun setNetworkAvatarBorderEnabled(enabled: Boolean) {
        store.edit { prefs -> prefs[networkAvatarBorderEnabledKey] = enabled }
    }

    override fun getNetworkAvatarBorderStyleFlow(): Flow<String> {
        return store.data.map { prefs ->
            prefs[networkAvatarBorderStyleKey]
                ?: if (prefs[networkAvatarBorderEnabledKey] == true) "medium" else "off"
        }.distinctUntilChanged()
    }

    override suspend fun setNetworkAvatarBorderStyle(style: String) {
        store.edit { prefs ->
            prefs[networkAvatarBorderStyleKey] = style
            prefs[networkAvatarBorderEnabledKey] = style != "off"
        }
    }

    override fun isNetworkAvatarBorderUnderlineFlow(): Flow<Boolean> {
        return store.data.map { prefs -> prefs[networkAvatarBorderUnderlineKey] ?: false }.distinctUntilChanged()
    }

    override suspend fun setNetworkAvatarBorderUnderline(underline: Boolean) {
        store.edit { prefs -> prefs[networkAvatarBorderUnderlineKey] = underline }
    }

    override fun getUnifiedAvatarsLayoutFlow(): Flow<String> {
        return store.data.map { prefs -> prefs[unifiedAvatarsLayoutKey] ?: "side_by_side" }.distinctUntilChanged()
    }

    override suspend fun setUnifiedAvatarsLayout(layout: String) {
        store.edit { prefs -> prefs[unifiedAvatarsLayoutKey] = layout }
    }

    override fun isNetworkBadgeDotEnabledFlow(): Flow<Boolean> {
        return store.data.map { prefs -> prefs[networkBadgeDotEnabledKey] ?: true }.distinctUntilChanged()
    }

    override suspend fun setNetworkBadgeDotEnabled(enabled: Boolean) {
        store.edit { prefs -> prefs[networkBadgeDotEnabledKey] = enabled }
    }

    override fun getCustomAppearanceJsonFlow(): Flow<String?> {
        return store.data.map { prefs -> prefs[customAppearanceJsonKey] }.distinctUntilChanged()
    }

    override suspend fun setCustomAppearanceJson(json: String?) {
        store.edit { prefs ->
            if (json != null) {
                prefs[customAppearanceJsonKey] = json
            } else {
                prefs.remove(customAppearanceJsonKey)
            }
        }
    }

    override fun isMinimalistChatHeaderEnabledFlow(): Flow<Boolean> {
        return store.data.map { prefs -> prefs[minimalistChatHeaderEnabledKey] ?: false }.distinctUntilChanged()
    }

    override suspend fun setMinimalistChatHeaderEnabled(enabled: Boolean) {
        store.edit { prefs -> prefs[minimalistChatHeaderEnabledKey] = enabled }
    }

    override suspend fun reset() {
        store.edit { it.clear() }
    }
}

private fun Preferences.readHomeserverHistory(): List<String> {
    return this[homeserverHistoryKey]
        ?.split(HOMESERVER_HISTORY_DELIMITER)
        ?.filter { it.isNotEmpty() }
        .orEmpty()
}

private fun BuildMeta.defaultLogLevel(): LogLevel {
    return when (buildType) {
        BuildType.DEBUG -> LogLevel.TRACE
        BuildType.NIGHTLY -> LogLevel.DEBUG
        BuildType.RELEASE -> LogLevel.INFO
    }
}
