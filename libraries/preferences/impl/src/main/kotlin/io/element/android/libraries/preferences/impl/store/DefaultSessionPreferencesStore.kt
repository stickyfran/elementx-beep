/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.impl.store

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File

class DefaultSessionPreferencesStore(
    context: Context,
    sessionId: SessionId,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) : SessionPreferencesStore {
    companion object {
        fun storeFile(context: Context, sessionId: SessionId): File {
            val hashedUserId = sessionId.value.hash().take(16)
            return context.preferencesDataStoreFile("session_${hashedUserId}_preferences")
        }

        @Volatile
        private var lastKnownHideNotEncryptedBadge: Boolean = false
    }

    private val sharePresenceKey = booleanPreferencesKey("sharePresence")
    private val sendPublicReadReceiptsKey = booleanPreferencesKey("sendPublicReadReceipts")
    private val renderReadReceiptsKey = booleanPreferencesKey("renderReadReceipts")
    private val sendTypingNotificationsKey = booleanPreferencesKey("sendTypingNotifications")
    private val renderTypingNotificationsKey = booleanPreferencesKey("renderTypingNotifications")
    private val skipSessionVerification = booleanPreferencesKey("skipSessionVerification")
    private val compressImages = booleanPreferencesKey("compressMedia")
    private val compressMediaPreset = stringPreferencesKey("compressMediaPreset")
    private val manualReadReceiptsKey = booleanPreferencesKey("manualReadReceipts")
    private val showManualReadBannerKey = booleanPreferencesKey("manualReadShowBanner")
    private val showManualReadBottomKey = booleanPreferencesKey("manualReadShowBottom")
    private val showManualReadInputBarKey = booleanPreferencesKey("manualReadShowInputBar")
    private val hideNotEncryptedBadgeKey = booleanPreferencesKey("hideNotEncryptedBadge")
    private val floatingAiButtonKey = booleanPreferencesKey("floatingAiButton")
    private val autoTranscribeVoiceNotesKey = booleanPreferencesKey("autoTranscribeVoiceNotes")

    private val dataStoreFile = storeFile(context, sessionId)
    private val fastPrefs = context.getSharedPreferences("beeper_session_fast_prefs", Context.MODE_PRIVATE)
    private val fastPrefHideNotEncryptedKey = "hideNotEncryptedBadge_${sessionId.value.hash().take(16)}"

    init {
        if (fastPrefs.contains(fastPrefHideNotEncryptedKey)) {
            lastKnownHideNotEncryptedBadge = fastPrefs.getBoolean(fastPrefHideNotEncryptedKey, false)
        } else if (dataStoreFile.exists()) {
            runCatching {
                val bytes = dataStoreFile.readBytes()
                val needle = "hideNotEncryptedBadge".toByteArray()
                val idx = bytes.indexOfSequence(needle)
                if (idx != -1 && idx + needle.size + 3 <= bytes.size) {
                    val isTrue = bytes[idx + needle.size + 3].toInt() == 1 ||
                        bytes[idx + needle.size + 2].toInt() == 1
                    lastKnownHideNotEncryptedBadge = isTrue
                    fastPrefs.edit().putBoolean(fastPrefHideNotEncryptedKey, isTrue).apply()
                }
            }
        }
    }

    private val store = PreferenceDataStoreFactory.create(
        scope = sessionCoroutineScope,
        migrations = listOf(
            SessionPreferencesStoreMigration(
                sharePresenceKey,
                sendPublicReadReceiptsKey,
            )
        ),
    ) { dataStoreFile }

    override suspend fun setSharePresence(enabled: Boolean) {
        update(sharePresenceKey, enabled)
        // Also update all the other settings
        setSendPublicReadReceipts(enabled)
        setRenderReadReceipts(enabled)
        setSendTypingNotifications(enabled)
        setRenderTypingNotifications(enabled)
    }

    override fun isSharePresenceEnabled(): Flow<Boolean> {
        return get(sharePresenceKey) { true }
    }

    override suspend fun setSendPublicReadReceipts(enabled: Boolean) = update(sendPublicReadReceiptsKey, enabled)
    override fun isSendPublicReadReceiptsEnabled(): Flow<Boolean> = get(sendPublicReadReceiptsKey) { true }

    override suspend fun setRenderReadReceipts(enabled: Boolean) = update(renderReadReceiptsKey, enabled)
    override fun isRenderReadReceiptsEnabled(): Flow<Boolean> = get(renderReadReceiptsKey) { true }

    override suspend fun setSendTypingNotifications(enabled: Boolean) = update(sendTypingNotificationsKey, enabled)
    override fun isSendTypingNotificationsEnabled(): Flow<Boolean> = get(sendTypingNotificationsKey) { true }

    override suspend fun setRenderTypingNotifications(enabled: Boolean) = update(renderTypingNotificationsKey, enabled)
    override fun isRenderTypingNotificationsEnabled(): Flow<Boolean> = get(renderTypingNotificationsKey) { true }

    override suspend fun setSkipSessionVerification(skip: Boolean) = update(skipSessionVerification, skip)
    override fun isSessionVerificationSkipped(): Flow<Boolean> = get(skipSessionVerification) { false }

    override suspend fun setOptimizeImages(compress: Boolean) = update(compressImages, compress)
    override fun doesOptimizeImages(): Flow<Boolean> = get(compressImages) { true }

    override suspend fun setVideoCompressionPreset(preset: VideoCompressionPreset) = update(compressMediaPreset, preset.name)
    override fun getVideoCompressionPreset(): Flow<VideoCompressionPreset> = get(compressMediaPreset) { VideoCompressionPreset.STANDARD.name }
        .map { tryOrNull { VideoCompressionPreset.valueOf(it) } ?: VideoCompressionPreset.STANDARD }

    override suspend fun setManualReadReceiptsEnabled(enabled: Boolean) = update(manualReadReceiptsKey, enabled)
    override fun isManualReadReceiptsEnabled(): Flow<Boolean> = get(manualReadReceiptsKey) { false }

    override suspend fun setShowManualReadBanner(enabled: Boolean) = update(showManualReadBannerKey, enabled)
    override fun isShowManualReadBannerEnabled(): Flow<Boolean> = get(showManualReadBannerKey) { true }

    override suspend fun setShowManualReadBottom(enabled: Boolean) = update(showManualReadBottomKey, enabled)
    override fun isShowManualReadBottomEnabled(): Flow<Boolean> = get(showManualReadBottomKey) { true }

    override suspend fun setShowManualReadInputBar(enabled: Boolean) = update(showManualReadInputBarKey, enabled)
    override fun isShowManualReadInputBarEnabled(): Flow<Boolean> = get(showManualReadInputBarKey) { true }

    private val hideNotEncryptedBadgeState = store.data
        .map { prefs ->
            val value = prefs[hideNotEncryptedBadgeKey] ?: false
            lastKnownHideNotEncryptedBadge = value
            fastPrefs.edit().putBoolean(fastPrefHideNotEncryptedKey, value).apply()
            value
        }
        .stateIn(
            scope = sessionCoroutineScope,
            started = SharingStarted.Eagerly,
            initialValue = lastKnownHideNotEncryptedBadge,
        )

    override suspend fun setHideNotEncryptedBadgeEnabled(enabled: Boolean) {
        lastKnownHideNotEncryptedBadge = enabled
        fastPrefs.edit().putBoolean(fastPrefHideNotEncryptedKey, enabled).apply()
        update(hideNotEncryptedBadgeKey, enabled)
    }

    override fun isHideNotEncryptedBadgeEnabled(): StateFlow<Boolean> = hideNotEncryptedBadgeState

    override suspend fun setFloatingAiButtonEnabled(enabled: Boolean) = update(floatingAiButtonKey, enabled)
    override fun isFloatingAiButtonEnabled(): Flow<Boolean> = get(floatingAiButtonKey) { true }

    override suspend fun setAutoTranscribeVoiceNotesEnabled(enabled: Boolean) = update(autoTranscribeVoiceNotesKey, enabled)
    override fun isAutoTranscribeVoiceNotesEnabled(): Flow<Boolean> = get(autoTranscribeVoiceNotesKey) { false }

    override suspend fun clear() {
        dataStoreFile.safeDelete()
    }

    private suspend fun <T> update(key: Preferences.Key<T>, value: T) {
        store.edit { prefs -> prefs[key] = value }
    }

    private fun <T> get(key: Preferences.Key<T>, default: () -> T): Flow<T> {
        return store.data.map { prefs -> prefs[key] ?: default() }
    }
}

private fun ByteArray.indexOfSequence(sequence: ByteArray): Int {
    if (sequence.isEmpty() || this.size < sequence.size) return -1
    val maxIdx = this.size - sequence.size
    for (i in 0..maxIdx) {
        var match = true
        for (j in sequence.indices) {
            if (this[i + j] != sequence[j]) {
                match = false
                break
            }
        }
        if (match) return i
    }
    return -1
}
