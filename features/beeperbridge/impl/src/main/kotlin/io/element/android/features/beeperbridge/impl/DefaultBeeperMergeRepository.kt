/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.features.beeperbridge.api.MergedContact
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
import java.util.concurrent.ConcurrentHashMap

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperMergeRepository @Inject constructor(
    private val matrixAccountDataService: MatrixAccountDataService,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : BeeperMergeRepository {
    private val dataStore = preferenceDataStoreFactory.create("beeper_merged_contacts")
    private val contactsKey = stringPreferencesKey("merged_contacts_json")
    private val legacyMigratedKey = booleanPreferencesKey("beeper_merged_legacy_migrated")

    private val _mergedContactsFlow = MutableStateFlow<Map<String, MergedContact>>(emptyMap())
    override val mergedContactsFlow: StateFlow<Map<String, MergedContact>> = _mergedContactsFlow.asStateFlow()

    private val roomToMergeId = ConcurrentHashMap<String, String>()

    companion object {
        const val ACCOUNT_DATA_KEY_CHATS = "com.beeper.merged_chats"
        const val ACCOUNT_DATA_KEY_CONTACTS = "com.beeper.merged_contacts"
        const val ACCOUNT_DATA_KEY_FALLBACK = "m.fluffybeep.merges"
        const val ACCOUNT_DATA_KEY = ACCOUNT_DATA_KEY_CHATS
        const val FALLBACK_ACCOUNT_DATA_KEY = ACCOUNT_DATA_KEY_FALLBACK
        private const val MILLIS_IN_SECOND = 1000L
    }

    init {
        sessionCoroutineScope.launch {
            try {
                val cachedJson = dataStore.data.first()[contactsKey] ?: "{}"
                val initialMap = parseContacts(cachedJson)
                if (initialMap.isNotEmpty()) {
                    updateState(initialMap)
                }
            } catch (e: Exception) {
                Timber.e(e, "BeeperMergeRepository: Failed to load cached merged contacts")
            }

            // Sync from remote Matrix Account Data with retry
            var attempts = 0
            while (attempts < 3) {
                val res = syncFromRemote()
                if (res.isSuccess && _mergedContactsFlow.value.isNotEmpty()) {
                    break
                }
                attempts++
                kotlinx.coroutines.delay(1000L * attempts)
            }
        }
    }

    private fun updateState(contacts: Map<String, MergedContact>) {
        _mergedContactsFlow.value = contacts
        roomToMergeId.clear()
        for ((mergeId, contact) in contacts) {
            for (roomId in contact.roomIds) {
                roomToMergeId[roomId] = mergeId
            }
        }
    }

    override suspend fun getMergedContacts(): Map<String, MergedContact> {
        return _mergedContactsFlow.value
    }

    override suspend fun getMergeForRoom(roomId: String): MergedContact? {
        val mergeId = roomToMergeId[roomId] ?: return null
        return _mergedContactsFlow.value[mergeId]
    }

    override suspend fun getSiblingRoomIds(roomId: String): List<String> {
        val contact = getMergeForRoom(roomId) ?: return emptyList()
        return contact.roomIds.filter { it != roomId }
    }

    override suspend fun saveMergedContact(contact: MergedContact): Result<Unit> {
        return runCatchingExceptions {
            val sanitized = contact.copy(
                displayName = DisplayNameSanitizer.sanitize(contact.displayName).ifEmpty { contact.displayName }
            )
            val updated = _mergedContactsFlow.value.toMutableMap()
            updated[sanitized.id] = sanitized
            persistAndSync(updated)
        }
    }

    override suspend fun deleteMergedContact(mergeId: String): Result<Unit> {
        return runCatchingExceptions {
            val updated = _mergedContactsFlow.value.toMutableMap()
            if (updated.remove(mergeId) != null) {
                persistAndSync(updated, deletedMergeId = mergeId)
            }
        }
    }

    override suspend fun addRoomToMerge(mergeId: String, roomId: String): Result<Unit> {
        return runCatchingExceptions {
            val contact = _mergedContactsFlow.value[mergeId] ?: error("Merge contact not found: $mergeId")
            if (!contact.roomIds.contains(roomId)) {
                val updatedContact = contact.copy(roomIds = contact.roomIds + roomId)
                val updated = _mergedContactsFlow.value.toMutableMap()
                updated[mergeId] = updatedContact
                persistAndSync(updated)
            }
        }
    }

    override suspend fun removeRoomFromMerge(mergeId: String, roomId: String): Result<Unit> {
        return runCatchingExceptions {
            val contact = _mergedContactsFlow.value[mergeId] ?: return@runCatchingExceptions
            val updatedRoomIds = contact.roomIds.filter { it != roomId }
            val updated = _mergedContactsFlow.value.toMutableMap()
            val deletedId = if (updatedRoomIds.isEmpty()) {
                updated.remove(mergeId)
                mergeId
            } else {
                updated[mergeId] = contact.copy(roomIds = updatedRoomIds)
                null
            }
            persistAndSync(updated, deletedMergeId = deletedId)
        }
    }

    override suspend fun reorderRoomsInMerge(mergeId: String, orderedRoomIds: List<String>): Result<Unit> {
        return runCatchingExceptions {
            val contact = _mergedContactsFlow.value[mergeId] ?: return@runCatchingExceptions
            // Keep any missing rooms at the end to prevent accidental loss
            val missing = contact.roomIds.filter { !orderedRoomIds.contains(it) }
            val newOrder = (orderedRoomIds.filter { contact.roomIds.contains(it) } + missing).distinct()
            val updated = _mergedContactsFlow.value.toMutableMap()
            updated[mergeId] = contact.copy(roomIds = newOrder)
            persistAndSync(updated)
        }
    }

    override suspend fun syncFromRemote(): Result<Unit> {
        return runCatchingExceptions {
            val isLegacyMigrated = dataStore.data.first()[legacyMigratedKey] ?: false
            val remoteContacts = mutableMapOf<String, MergedContact>()

            if (!isLegacyMigrated) {
                // First sync / migration: union all 3 keys to guarantee no contact merges are lost
                val keys = listOf(
                    ACCOUNT_DATA_KEY_CHATS,
                    ACCOUNT_DATA_KEY_CONTACTS,
                    ACCOUNT_DATA_KEY_FALLBACK,
                )
                for (key in keys) {
                    val remoteJson = matrixAccountDataService.getAccountData(key).getOrNull()
                    if (!remoteJson.isNullOrBlank()) {
                        val parsed = parseContacts(remoteJson)
                        if (parsed.isNotEmpty()) {
                            Timber.d("BeeperMergeRepository: Found %d merged contacts during migration from key %s", parsed.size, key)
                            remoteContacts.putAll(parsed)
                        }
                    }
                }

                if (remoteContacts.isNotEmpty()) {
                    Timber.d("BeeperMergeRepository: Migrated and consolidated %d merged contacts to %s", remoteContacts.size, ACCOUNT_DATA_KEY_CHATS)
                    val jsonStr = serializeContacts(remoteContacts)
                    matrixAccountDataService.setAccountData(ACCOUNT_DATA_KEY_CHATS, jsonStr)
                    dataStore.edit { prefs ->
                        prefs[contactsKey] = jsonStr
                        prefs[legacyMigratedKey] = true
                    }
                    updateState(remoteContacts)
                }
            } else {
                // Fast path for all subsequent syncs: query modern key com.beeper.merged_chats
                val primaryJson = matrixAccountDataService.getAccountData(ACCOUNT_DATA_KEY_CHATS).getOrNull()
                if (!primaryJson.isNullOrBlank()) {
                    val parsed = parseContacts(primaryJson)
                    remoteContacts.putAll(parsed)
                }

                // Safety fallback: if primary key was unexpectedly empty, check fallback keys
                if (remoteContacts.isEmpty()) {
                    val fallbackKeys = listOf(
                        ACCOUNT_DATA_KEY_CONTACTS,
                        ACCOUNT_DATA_KEY_FALLBACK,
                    )
                    for (key in fallbackKeys) {
                        val fallbackJson = matrixAccountDataService.getAccountData(key).getOrNull()
                        if (!fallbackJson.isNullOrBlank()) {
                            val parsed = parseContacts(fallbackJson)
                            if (parsed.isNotEmpty()) {
                                remoteContacts.putAll(parsed)
                                break
                            }
                        }
                    }
                }

                if (remoteContacts.isNotEmpty()) {
                    Timber.d("BeeperMergeRepository: Synced %d total merged contacts from remote", remoteContacts.size)
                    dataStore.edit { prefs ->
                        prefs[contactsKey] = serializeContacts(remoteContacts)
                    }
                    updateState(remoteContacts)
                }
            }
        }.onFailure {
            Timber.e(it, "BeeperMergeRepository: Failed to sync merged contacts from remote")
        }
    }

    private suspend fun persistAndSync(contacts: Map<String, MergedContact>, deletedMergeId: String? = null) {
        val remoteContacts = mutableMapOf<String, MergedContact>()
        val keys = listOf(
            ACCOUNT_DATA_KEY_CHATS,
            ACCOUNT_DATA_KEY_CONTACTS,
            ACCOUNT_DATA_KEY_FALLBACK,
        )
        for (key in keys) {
            val remoteJson = matrixAccountDataService.getAccountData(key).getOrNull()
            if (!remoteJson.isNullOrBlank()) {
                val parsed = parseContacts(remoteJson)
                remoteContacts.putAll(parsed)
            }
        }

        val merged = remoteContacts.toMutableMap()
        if (deletedMergeId != null) {
            merged.remove(deletedMergeId)
        }
        merged.putAll(contacts)

        updateState(merged)
        val jsonStr = serializeContacts(merged)
        dataStore.edit { prefs ->
            prefs[contactsKey] = jsonStr
        }
        matrixAccountDataService.setAccountData(ACCOUNT_DATA_KEY_CHATS, jsonStr)
        matrixAccountDataService.setAccountData(ACCOUNT_DATA_KEY_CONTACTS, jsonStr)
        matrixAccountDataService.setAccountData(ACCOUNT_DATA_KEY_FALLBACK, jsonStr)
    }

    private fun parseContacts(jsonStr: String): Map<String, MergedContact> {
        val result = mutableMapOf<String, MergedContact>()
        val trimmed = jsonStr.trim()
        if (trimmed.isBlank() || trimmed == "{}" || trimmed == "[]") return result
        try {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                parseContactsFromArray(arr, result)
                return result
            }

            val root = JSONObject(trimmed)

            // Format 1: Beeper / FluffyBeep standard: { "contacts": { "<id>": { ... } } }
            val contactsObj = root.optJSONObject("contacts")
                ?: root.optJSONObject("merged_chats")
                ?: root.optJSONObject("chats")
            if (contactsObj != null) {
                parseContactsFromObject(contactsObj, result)
            }

            // Format 2: Fallback array: { "merges": [ { "id": "...", ... } ] }
            val mergesArray = root.optJSONArray("merges")
                ?: root.optJSONArray("chats")
                ?: root.optJSONArray("contacts")
                ?: root.optJSONArray("merged_chats")
            if (mergesArray != null && result.isEmpty()) {
                parseContactsFromArray(mergesArray, result)
            }

            // Format 3: Flat dictionary: { "<id>": { "displayName": "...", "roomIds": [...] } }
            if (result.isEmpty()) {
                parseContactsFromObject(root, result)
            }
        } catch (e: Exception) {
            Timber.e(e, "BeeperMergeRepository: Error parsing merged contacts JSON")
        }
        return result
    }

    private fun parseContactsFromObject(objMap: JSONObject, result: MutableMap<String, MergedContact>) {
        val keys = objMap.keys()
        while (keys.hasNext()) {
            val mergeId = keys.next()
            if (mergeId == "contacts" || mergeId == "merges" || mergeId == "merged_chats" || mergeId == "chats" || mergeId.startsWith("_")) continue
            val obj = objMap.optJSONObject(mergeId) ?: continue
            val contact = parseSingleContact(mergeId, obj) ?: continue
            result[mergeId] = contact
        }
    }

    private fun parseContactsFromArray(arr: JSONArray, result: MutableMap<String, MergedContact>) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mergeId = obj.optString("id").takeIf { it.isNotBlank() }
                ?: obj.optString("merge_id").takeIf { it.isNotBlank() }
                ?: obj.optString("mergeId").takeIf { it.isNotBlank() }
                ?: "mc_${System.currentTimeMillis()}_$i"
            val contact = parseSingleContact(mergeId, obj) ?: continue
            result[mergeId] = contact
        }
    }

    private fun parseSingleContact(mergeId: String, obj: JSONObject): MergedContact? {
        val rawName = obj.optString("displayName", "")
            .ifEmpty { obj.optString("display_name", "") }
            .ifEmpty { obj.optString("name", "") }
            .ifEmpty { obj.optString("title", "") }
        val displayName = DisplayNameSanitizer.sanitize(rawName).ifEmpty { rawName }
        val avatarMxc = obj.optString("avatarMxc").takeIf { it.isNotBlank() }
            ?: obj.optString("avatar_mxc").takeIf { it.isNotBlank() }
            ?: obj.optString("avatar_url").takeIf { it.isNotBlank() }
            ?: obj.optString("avatarUrl").takeIf { it.isNotBlank() }

        val roomIdsList = mutableListOf<String>()
        val roomIdsArray = obj.optJSONArray("roomIds")
            ?: obj.optJSONArray("room_ids")
            ?: obj.optJSONArray("rooms")
            ?: obj.optJSONArray("chats")
            ?: obj.optJSONArray("chat_ids")
        if (roomIdsArray != null) {
            for (i in 0 until roomIdsArray.length()) {
                val rId = roomIdsArray.optString(i)
                if (rId.isNotBlank()) roomIdsList.add(rId)
            }
        }

        if (roomIdsList.isEmpty() && displayName.isBlank()) {
            return null
        }

        val phoneContactId = obj.optString("phoneContactId").takeIf { it.isNotBlank() }
            ?: obj.optString("phone_contact_id").takeIf { it.isNotBlank() }
        val customWhatsAppPhone = obj.optString("customWhatsAppPhone").takeIf { it.isNotBlank() }
            ?: obj.optString("custom_whatsapp_phone").takeIf { it.isNotBlank() }
        val customInstagramHandle = obj.optString("customInstagramHandle").takeIf { it.isNotBlank() }
            ?: obj.optString("custom_instagram_handle").takeIf { it.isNotBlank() }
        val createdAt = obj.optLong("createdAt", obj.optLong("created_at", System.currentTimeMillis() / MILLIS_IN_SECOND))

        return MergedContact(
            id = mergeId,
            displayName = displayName,
            avatarMxc = avatarMxc,
            roomIds = roomIdsList,
            phoneContactId = phoneContactId,
            customWhatsAppPhone = customWhatsAppPhone,
            customInstagramHandle = customInstagramHandle,
            createdAt = createdAt,
        )
    }

    private fun serializeContacts(contacts: Map<String, MergedContact>): String {
        val root = JSONObject()
        val contactsObj = JSONObject()
        for ((mergeId, contact) in contacts) {
            val obj = JSONObject()
            obj.put("displayName", contact.displayName)
            contact.avatarMxc?.let { obj.put("avatarMxc", it) }
            val roomIdsArray = JSONArray()
            contact.roomIds.forEach { roomIdsArray.put(it) }
            obj.put("roomIds", roomIdsArray)
            contact.phoneContactId?.let { obj.put("phoneContactId", it) }
            contact.customWhatsAppPhone?.let { obj.put("customWhatsAppPhone", it) }
            contact.customInstagramHandle?.let { obj.put("customInstagramHandle", it) }
            obj.put("createdAt", contact.createdAt)
            contactsObj.put(mergeId, obj)
        }
        root.put("contacts", contactsObj)
        return root.toString()
    }
}
