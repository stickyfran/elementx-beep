/*
 * Copyright (c) 2026 Element Creations Ltd.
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
import io.element.android.features.beeperbridge.api.BeeperDossierRepository
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.ContactDossier
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperDossierRepository @Inject constructor(
    private val matrixAccountDataService: MatrixAccountDataService,
    private val beeperMergeRepository: BeeperMergeRepository,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : BeeperDossierRepository {
    private val dataStore = preferenceDataStoreFactory.create("beeper_contact_dossiers")
    private val dossiersKey = stringPreferencesKey("contact_dossiers_json")

    private val _dossiersFlow = MutableStateFlow<Map<String, ContactDossier>>(emptyMap())
    override val dossiersFlow: StateFlow<Map<String, ContactDossier>> = _dossiersFlow.asStateFlow()

    companion object {
        const val ACCOUNT_DATA_KEY_DOSSIERS = "com.beeper.contact_dossiers"
        private const val MILLIS_IN_SECOND = 1000L
    }

    init {
        sessionCoroutineScope.launch {
            try {
                val cachedJson = dataStore.data.first()[dossiersKey] ?: "{}"
                val initialMap = parseDossiers(cachedJson)
                if (initialMap.isNotEmpty()) {
                    _dossiersFlow.value = initialMap
                }
            } catch (e: Exception) {
                Timber.e(e, "BeeperDossierRepository: Failed to load cached dossiers")
            }

            // Sync from remote Matrix Account Data
            var attempts = 0
            while (attempts < 3) {
                val res = syncFromRemote()
                if (res.isSuccess && _dossiersFlow.value.isNotEmpty()) {
                    break
                }
                attempts++
                kotlinx.coroutines.delay(1000L * attempts)
            }
        }
    }

    override suspend fun getDossier(id: String): ContactDossier? {
        return _dossiersFlow.value[id]
    }

    override suspend fun getDossierForRoom(roomId: String): ContactDossier? {
        val currentMap = _dossiersFlow.value
        // 1. Check direct roomId match
        currentMap[roomId]?.let { return it }

        // 2. Check if part of a merged contact
        val merge = beeperMergeRepository.getMergeForRoom(roomId)
        if (merge != null) {
            currentMap[merge.id]?.let { return it }
            // Or if stored under another sibling roomId in the merge
            for (siblingRoomId in merge.roomIds) {
                currentMap[siblingRoomId]?.let { return it }
            }
        }
        return null
    }

    override suspend fun saveDossier(dossier: ContactDossier): Result<Unit> {
        return runCatchingExceptions {
            val updated = _dossiersFlow.value.toMutableMap()
            // If roomId is part of a merge, map it to the mergeId so sibling rooms share it
            val targetId = beeperMergeRepository.getMergeForRoom(dossier.id)?.id ?: dossier.id
            val finalDossier = dossier.copy(id = targetId, lastUpdated = System.currentTimeMillis() / MILLIS_IN_SECOND)
            updated[targetId] = finalDossier
            persistAndSync(updated)
        }
    }

    override suspend fun mergeExtractedFacts(id: String, extracted: ContactDossier): Result<ContactDossier> {
        return runCatchingExceptions {
            val targetId = beeperMergeRepository.getMergeForRoom(id)?.id ?: id
            val existing = _dossiersFlow.value[targetId] ?: _dossiersFlow.value[id]

            val mergedEvents = if (existing != null) {
                val combined = existing.keyEvents.toMutableList()
                for (event in extracted.keyEvents) {
                    if (event.isNotBlank() && combined.none { it.equals(event.trim(), ignoreCase = true) }) {
                        combined.add(event.trim())
                    }
                }
                combined
            } else {
                extracted.keyEvents.filter { it.isNotBlank() }
            }

            val merged = ContactDossier(
                id = targetId,
                education = extracted.education?.takeIf { it.isNotBlank() } ?: existing?.education,
                occupation = extracted.occupation?.takeIf { it.isNotBlank() } ?: existing?.occupation,
                location = extracted.location?.takeIf { it.isNotBlank() } ?: existing?.location,
                birthday = extracted.birthday?.takeIf { it.isNotBlank() } ?: existing?.birthday,
                keyEvents = mergedEvents,
                lastUpdated = System.currentTimeMillis() / MILLIS_IN_SECOND,
            )

            val updatedMap = _dossiersFlow.value.toMutableMap()
            updatedMap[targetId] = merged
            persistAndSync(updatedMap)
            merged
        }
    }

    override suspend fun deleteDossier(id: String): Result<Unit> {
        return runCatchingExceptions {
            val updated = _dossiersFlow.value.toMutableMap()
            if (updated.remove(id) != null) {
                persistAndSync(updated)
            }
        }
    }

    override suspend fun syncFromRemote(): Result<Unit> {
        return runCatchingExceptions {
            val remoteJson = matrixAccountDataService.getAccountData(ACCOUNT_DATA_KEY_DOSSIERS).getOrNull()
            if (!remoteJson.isNullOrBlank()) {
                val parsed = parseDossiers(remoteJson)
                if (parsed.isNotEmpty()) {
                    Timber.d("BeeperDossierRepository: Synced %d dossiers from remote", parsed.size)
                    dataStore.edit { prefs ->
                        prefs[dossiersKey] = serializeDossiers(parsed)
                    }
                    _dossiersFlow.value = parsed
                }
            }
        }.onFailure {
            Timber.e(it, "BeeperDossierRepository: Failed to sync dossiers from remote")
        }
    }

    private suspend fun persistAndSync(dossiers: Map<String, ContactDossier>) {
        _dossiersFlow.value = dossiers
        val jsonStr = serializeDossiers(dossiers)
        dataStore.edit { prefs ->
            prefs[dossiersKey] = jsonStr
        }
        matrixAccountDataService.setAccountData(ACCOUNT_DATA_KEY_DOSSIERS, jsonStr)
    }

    private fun parseDossiers(jsonStr: String): Map<String, ContactDossier> {
        val result = mutableMapOf<String, ContactDossier>()
        val trimmed = jsonStr.trim()
        if (trimmed.isBlank() || trimmed == "{}" || trimmed == "[]") return result
        try {
            val root = JSONObject(trimmed)
            val dossiersObj = root.optJSONObject("dossiers") ?: root
            val keys = dossiersObj.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                if (id == "dossiers" || id.startsWith("_")) continue
                val obj = dossiersObj.optJSONObject(id) ?: continue

                val eventsList = mutableListOf<String>()
                val eventsArray = obj.optJSONArray("keyEvents")
                    ?: obj.optJSONArray("key_events")
                    ?: obj.optJSONArray("events")
                if (eventsArray != null) {
                    for (i in 0 until eventsArray.length()) {
                        val ev = eventsArray.optString(i)
                        if (ev.isNotBlank()) eventsList.add(ev)
                    }
                }

                val dossier = ContactDossier(
                    id = id,
                    education = obj.optString("education").takeIf { it.isNotBlank() },
                    occupation = obj.optString("occupation").takeIf { it.isNotBlank() }
                        ?: obj.optString("work").takeIf { it.isNotBlank() },
                    location = obj.optString("location").takeIf { it.isNotBlank() }
                        ?: obj.optString("city").takeIf { it.isNotBlank() },
                    birthday = obj.optString("birthday").takeIf { it.isNotBlank() },
                    keyEvents = eventsList,
                    lastUpdated = obj.optLong("lastUpdated", obj.optLong("last_updated", System.currentTimeMillis() / MILLIS_IN_SECOND)),
                )
                result[id] = dossier
            }
        } catch (e: Exception) {
            Timber.e(e, "BeeperDossierRepository: Error parsing dossiers JSON")
        }
        return result
    }

    private fun serializeDossiers(dossiers: Map<String, ContactDossier>): String {
        val root = JSONObject()
        val dossiersObj = JSONObject()
        for ((id, dossier) in dossiers) {
            val obj = JSONObject()
            dossier.education?.let { obj.put("education", it) }
            dossier.occupation?.let { obj.put("occupation", it) }
            dossier.location?.let { obj.put("location", it) }
            dossier.birthday?.let { obj.put("birthday", it) }
            val eventsArr = JSONArray()
            dossier.keyEvents.forEach { eventsArr.put(it) }
            obj.put("keyEvents", eventsArr)
            obj.put("lastUpdated", dossier.lastUpdated)
            dossiersObj.put(id, obj)
        }
        root.put("dossiers", dossiersObj)
        return root.toString()
    }
}
