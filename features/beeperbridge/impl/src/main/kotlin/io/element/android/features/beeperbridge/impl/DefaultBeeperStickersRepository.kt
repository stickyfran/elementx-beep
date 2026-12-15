/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.BeeperSticker
import io.element.android.features.beeperbridge.api.BeeperStickersRepository
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import kotlin.math.roundToInt

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperStickersRepository @Inject constructor(
    private val matrixAccountDataService: MatrixAccountDataService,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : BeeperStickersRepository {
    private val dataStore = preferenceDataStoreFactory.create("beeper_stickers")
    private val stickersKey = stringPreferencesKey("user_emotes_json")

    companion object {
        const val ACCOUNT_DATA_KEY = "im.ponies.user_emotes"
    }

    init {
        sessionCoroutineScope.launch {
            syncFromRemote()
        }
    }

    override fun getStickersFlow(): Flow<List<BeeperSticker>> {
        return dataStore.data.map { prefs ->
            val jsonStr = prefs[stickersKey] ?: "{}"
            parseStickers(jsonStr)
        }
    }

    override suspend fun getStickers(): List<BeeperSticker> {
        return getStickersFlow().first()
    }

    override suspend fun syncFromRemote(): Result<Unit> {
        return runCatchingExceptions {
            val remoteJson = matrixAccountDataService.getAccountData(ACCOUNT_DATA_KEY).getOrNull()
            if (!remoteJson.isNullOrBlank()) {
                dataStore.edit { prefs ->
                    prefs[stickersKey] = remoteJson
                }
                Timber.d("BeeperStickersRepository: Synced stickers from remote")
            }
        }.onFailure {
            Timber.e(it, "BeeperStickersRepository: Failed to sync stickers from remote")
        }
    }

    override suspend fun addSticker(
        url: String,
        body: String,
        width: Int?,
        height: Int?,
        mimeType: String?,
    ): Result<Boolean> {
        return runCatchingExceptions {
            val currentJsonStr = dataStore.data.map { it[stickersKey] ?: "{}" }.first()
            val root = if (currentJsonStr.isNotBlank() && currentJsonStr.trim().startsWith("{")) {
                JSONObject(currentJsonStr)
            } else {
                JSONObject()
            }

            if (!root.has("pack")) {
                val packObj = JSONObject()
                packObj.put("display_name", "Mis stickers")
                val usageArray = JSONArray().apply { put("sticker") }
                packObj.put("usage", usageArray)
                root.put("pack", packObj)
            }

            val imagesObj = if (root.has("images")) {
                root.getJSONObject("images")
            } else {
                val newImages = JSONObject()
                root.put("images", newImages)
                newImages
            }

            // Check duplicate by url
            val keys = imagesObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = imagesObj.optJSONObject(key)
                if (item?.optString("url") == url) {
                    return@runCatchingExceptions false
                }
            }

            // Calculate scaled dimension (RFC / FluffyBeep 256px max)
            val (finalW, finalH) = if (width != null && height != null && width > 0 && height > 0) {
                val ratio = width.toFloat() / height.toFloat()
                if (width > height) {
                    256 to (256f / ratio).roundToInt()
                } else {
                    (256f * ratio).roundToInt() to 256
                }
            } else {
                256 to 256
            }

            val stickerObj = JSONObject().apply {
                put("url", url)
                put("body", body.ifBlank { "sticker" })
                val infoObj = JSONObject().apply {
                    put("w", finalW)
                    put("h", finalH)
                    if (!mimeType.isNullOrBlank()) {
                        put("mimetype", mimeType)
                    }
                }
                put("info", infoObj)
                val usageArray = JSONArray().apply { put("sticker") }
                put("usage", usageArray)
            }

            val stickerCode = "sticker_${System.currentTimeMillis()}"
            imagesObj.put(stickerCode, stickerObj)

            val fullJson = root.toString()
            dataStore.edit { prefs ->
                prefs[stickersKey] = fullJson
            }

            matrixAccountDataService.setAccountData(ACCOUNT_DATA_KEY, fullJson)
            true
        }
    }

    private fun parseStickers(jsonStr: String): List<BeeperSticker> {
        val result = mutableListOf<Pair<Long, BeeperSticker>>()
        if (jsonStr.isBlank()) return emptyList()
        try {
            val root = JSONObject(jsonStr.trim())
            val images = root.optJSONObject("images") ?: return emptyList()
            val keys = images.keys()
            var index = 0L
            while (keys.hasNext()) {
                val key = keys.next()
                val item = images.optJSONObject(key) ?: continue
                val url = item.optString("url")
                if (url.isBlank()) continue
                val body = item.optString("body", "sticker")
                val info = item.optJSONObject("info")
                val w = info?.optInt("w", 256) ?: 256
                val h = info?.optInt("h", 256) ?: 256
                val mime = info?.optString("mimetype", "image/webp") ?: "image/webp"
                val sortKey = key.removePrefix("sticker_").toLongOrNull() ?: index
                index++

                result.add(
                    sortKey to BeeperSticker(
                        id = key,
                        url = url,
                        body = body,
                        width = w,
                        height = h,
                        mimeType = mime,
                    )
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "BeeperStickersRepository: Failed to parse stickers JSON")
        }
        return result.sortedByDescending { it.first }.map { it.second }
    }
}
