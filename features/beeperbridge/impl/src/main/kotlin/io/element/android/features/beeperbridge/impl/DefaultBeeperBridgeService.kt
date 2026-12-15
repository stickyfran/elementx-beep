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
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperLabel
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperRoomData
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperBridgeService @Inject constructor(
    private val matrixClient: MatrixClient,
    private val bridgedDmDetector: BridgedDmDetector,
    private val matrixAccountDataService: MatrixAccountDataService,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : BeeperBridgeService {
    private val dataStore = preferenceDataStoreFactory.create("beeper_room_metadata_cache")
    private val metadataCacheKey = stringPreferencesKey("room_metadata_json")
    private val roomHandlesCacheKey = stringPreferencesKey("room_handles_json")
    private val cache = ConcurrentHashMap<String, BeeperRoomData>()
    private val directRoomToNetwork = ConcurrentHashMap<String, BeeperNetwork>()
    private val directRoomToUserId = ConcurrentHashMap<String, String>()
    private val roomInstagramHandles = ConcurrentHashMap<String, String>()
    private val roomWhatsAppPhones = ConcurrentHashMap<String, String>()

    private val _cacheUpdates = MutableSharedFlow<String>(extraBufferCapacity = 512)
    override val cacheUpdates: Flow<String> = _cacheUpdates
    private val persistTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        sessionCoroutineScope.launch {
            loadPersistedRoomCache()
            loadPersistedRoomHandles()
            loadDirectChatsMap()
            loadRoomHandlesMap()
        }
        sessionCoroutineScope.launch {
            persistTrigger
                .debounce(500.milliseconds)
                .collect {
                    persistRoomCache()
                }
        }
    }

    private suspend fun loadPersistedRoomCache() {
        try {
            val rawJson = dataStore.data.first()[metadataCacheKey] ?: return
            if (rawJson.isBlank() || rawJson == "{}") return
            val root = JSONObject(rawJson)
            val keys = root.keys()
            var loaded = 0
            while (keys.hasNext()) {
                val roomId = keys.next()
                val obj = root.optJSONObject(roomId) ?: continue
                val networkName = obj.optString("n")
                val network = BeeperNetwork.entries.firstOrNull { it.name == networkName } ?: BeeperNetwork.UNKNOWN
                val avatarUrl = obj.optString("a").takeIf { it.isNotBlank() }
                val displayName = obj.optString("d").takeIf { it.isNotBlank() }
                val isFakeDm = obj.optBoolean("f", false)
                val roomData = BeeperRoomData(
                    network = network,
                    isFakeDm = isFakeDm,
                    overrideDisplayName = displayName,
                    overrideAvatarUrl = avatarUrl,
                    networkKey = network.takeIf { it != BeeperNetwork.UNKNOWN }?.name?.lowercase(),
                    fromCache = true,
                )
                cache.putIfAbsent(roomId, roomData)
                loaded++
            }
            if (loaded > 0) {
                Timber.d("BeeperBridge: Loaded $loaded persisted room metadata entries from DataStore")
                _cacheUpdates.tryEmit("cache_loaded")
            }
        } catch (e: Exception) {
            Timber.e(e, "BeeperBridge: Failed to load persisted room metadata cache")
        }
    }

    private suspend fun persistRoomCache() {
        try {
            val snapshot = cache.entries.toList()
            val root = JSONObject()
            for ((roomId, data) in snapshot) {
                val hasMetadata = !data.overrideAvatarUrl.isNullOrBlank() ||
                    !data.overrideDisplayName.isNullOrBlank() ||
                    (!data.fromCache && data.network != BeeperNetwork.UNKNOWN)
                if (!hasMetadata) continue
                val obj = JSONObject()
                obj.put("n", data.network.name)
                obj.put("f", data.isFakeDm)
                data.overrideDisplayName?.takeIf { it.isNotBlank() }?.let { obj.put("d", it) }
                data.overrideAvatarUrl?.takeIf { it.isNotBlank() }?.let { obj.put("a", it) }
                root.put(roomId, obj)
            }
            val serialized = root.toString()
            dataStore.edit { prefs ->
                prefs[metadataCacheKey] = serialized
            }
        } catch (e: Exception) {
            Timber.e(e, "BeeperBridge: Failed to persist room metadata cache")
        }
    }

    override suspend fun syncDirectChats(): Result<Unit> {
        return try {
            loadDirectChatsMap()
            loadRoomHandlesMap()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getInstagramHandleForRoom(roomId: String): String? = roomInstagramHandles[roomId]

    override fun getWhatsAppPhoneForRoom(roomId: String): String? = roomWhatsAppPhones[roomId]

    private suspend fun loadPersistedRoomHandles() {
        try {
            val rawJson = dataStore.data.first()[roomHandlesCacheKey] ?: return
            parseRoomHandles(rawJson)
        } catch (e: Exception) {
            Timber.e(e, "BeeperBridge: Failed to load persisted room handles")
        }
    }

    private suspend fun loadRoomHandlesMap() {
        val jsonStr = matrixAccountDataService.getAccountData("com.beeper.room_handles").getOrNull() ?: return
        if (parseRoomHandles(jsonStr) > 0) {
            dataStore.edit { prefs ->
                prefs[roomHandlesCacheKey] = jsonStr
            }
            _cacheUpdates.tryEmit("com.beeper.room_handles")
        }
    }

    private fun parseRoomHandles(rawJson: String): Int {
        if (rawJson.isBlank() || rawJson == "{}") return 0
        return try {
            val root = JSONObject(rawJson)
            val rooms = root.optJSONObject("rooms") ?: root
            val keys = rooms.keys()
            var count = 0
            while (keys.hasNext()) {
                val roomId = keys.next()
                val entry = rooms.optJSONObject(roomId) ?: continue
                entry.optString("instagram").trim().removePrefix("@").takeIf { it.isNotBlank() }?.let {
                    roomInstagramHandles[roomId] = it
                    count++
                }
                entry.optString("whatsapp").trim().takeIf { it.isNotBlank() }?.let {
                    roomWhatsAppPhones[roomId] = it
                    count++
                }
            }
            Timber.d("BeeperBridge: Loaded $count room handles from account data")
            count
        } catch (e: Exception) {
            Timber.e(e, "BeeperBridge: Failed to parse com.beeper.room_handles")
            0
        }
    }

    private suspend fun loadDirectChatsMap() {
        val result = matrixAccountDataService.getAccountData("m.direct")
        val jsonStr = result.getOrNull() ?: return
        try {
            val json = JSONObject(jsonStr)
            val keys = json.keys()
            var count = 0
            while (keys.hasNext()) {
                val userId = keys.next()
                val detectedNetwork = BeeperNetworkMap.detectNetwork(userId)
                val roomArray = json.optJSONArray(userId) ?: continue
                for (i in 0 until roomArray.length()) {
                    val roomId = roomArray.optString(i)
                    if (roomId.isNotBlank()) {
                        directRoomToUserId[roomId] = userId
                        if (detectedNetwork != null && detectedNetwork != BeeperNetwork.UNKNOWN) {
                            directRoomToNetwork[roomId] = detectedNetwork
                            cache.computeIfAbsent(roomId) {
                                BeeperRoomData(
                                    network = detectedNetwork,
                                    isFakeDm = true,
                                    networkKey = detectedNetwork.name.lowercase(),
                                    fromCache = true,
                                )
                            }
                            count++
                        }
                    }
                }
            }
            Timber.d("BeeperBridge: Loaded m.direct map with $count bridged DMs")
            _cacheUpdates.tryEmit("m.direct")
        } catch (e: Exception) {
            Timber.e(e, "BeeperBridge: Failed to parse m.direct account data")
        }
    }

    override fun isEnabled(): Boolean {
        return true // Default for now
    }

    override fun getRoomData(roomId: String): BeeperRoomData? {
        val cached = cache[roomId]
        if (cached != null) return cached
        val network = directRoomToNetwork[roomId] ?: directRoomToUserId[roomId]?.let { BeeperNetworkMap.detectNetwork(it) }
        if (network != null) {
            val roomData = BeeperRoomData(
                network = network,
                isFakeDm = true,
                networkKey = network.name.lowercase(),
                fromCache = true,
            )
            cache[roomId] = roomData
            return roomData
        }
        return null
    }

    override fun setRoomData(roomId: String, data: BeeperRoomData) {
        val existing = cache[roomId]
        val merged = if (existing == null) {
            data
        } else {
            data.copy(
                network = data.network.takeIf { it != BeeperNetwork.UNKNOWN } ?: existing.network,
                isFakeDm = data.isFakeDm || existing.isFakeDm,
                botMxid = data.botMxid ?: existing.botMxid,
                realContactMxid = data.realContactMxid ?: existing.realContactMxid,
                overrideDisplayName = data.overrideDisplayName ?: existing.overrideDisplayName,
                overrideAvatarUrl = data.overrideAvatarUrl ?: existing.overrideAvatarUrl,
                networkKey = data.networkKey ?: existing.networkKey,
                fromCache = data.fromCache && existing.fromCache,
            )
        }
        cache[roomId] = merged
        val hasMetadata = !merged.overrideAvatarUrl.isNullOrBlank() || !merged.overrideDisplayName.isNullOrBlank()
        if (hasMetadata && merged != existing) {
            persistTrigger.tryEmit(Unit)
        }
    }

    override fun getNetworkForRoom(roomId: String): BeeperNetwork? {
        val cached = cache[roomId]?.network
        if (cached != null && cached != BeeperNetwork.UNKNOWN) {
            return cached
        }
        val fromDirect = directRoomToNetwork[roomId]
        if (fromDirect != null) {
            return fromDirect
        }
        val userId = directRoomToUserId[roomId]
        if (userId != null) {
            val net = BeeperNetworkMap.detectNetwork(userId)
            if (net != null) {
                directRoomToNetwork[roomId] = net
                return net
            }
        }
        val heuristic = BeeperNetworkMap.detectNetworkFromIdentifier(roomId)
        if (heuristic != null) return heuristic
        return cached
    }

    override fun isFakeDm(roomId: String): Boolean {
        return cache[roomId]?.isFakeDm == true || directRoomToNetwork.containsKey(roomId)
    }

    override fun getLabels(): List<BeeperLabel> {
        return emptyList()
    }

    override fun getHiddenNetworks(): Set<String> {
        return emptySet()
    }

    override suspend fun invalidateCache() {
        cache.clear()
        dataStore.edit { it.remove(metadataCacheKey) }
    }

    override suspend fun refreshRoomData(roomId: String) {
        val existing = cache[roomId]
        if (existing != null && existing.network != BeeperNetwork.UNKNOWN && !existing.fromCache && existing.overrideDisplayName != null &&
            existing.overrideAvatarUrl != null) {
                return
            }

        try {
            withContext(Dispatchers.IO) {
                matrixClient.getRoom(RoomId(roomId))?.use { room ->
                    val members = room.getMembers(limit = 10).getOrNull() ?: emptyList()
                    val roomInfo = room.info()
                    val roomName = roomInfo.rawName

                    val membersList = if (members.isNotEmpty()) {
                        members.map { member ->
                            RoomMemberStub(
                                userId = member.userId.value,
                                isLocalUser = member.userId == matrixClient.sessionId,
                                avatarUrl = member.avatarUrl,
                                displayName = member.displayName
                            )
                        }
                    } else {
                        roomInfo.heroes.map { hero ->
                            RoomMemberStub(
                                userId = hero.userId.value,
                                isLocalUser = hero.userId == matrixClient.sessionId,
                                avatarUrl = hero.avatarUrl,
                                displayName = hero.displayName
                            )
                        }
                    }

                    val result = bridgedDmDetector.analyze(
                        roomName = roomName ?: roomInfo.name,
                        members = membersList
                    )

                    Timber.d(
                        "BeeperBridge: refreshRoomData for %s - members: %d, rawName: '%s', isFakeDm: %b, network: %s",
                        roomId,
                        membersList.size,
                        roomName,
                        result.isFakeDm,
                        result.network
                    )

                    val rawDisplayName = if (result.isFakeDm) {
                        membersList.find { it.userId == result.contactMxid }?.displayName
                            ?: room.getDirectRoomMember()?.displayName
                            ?: roomInfo.heroes.firstOrNull()?.displayName
                            ?: roomName
                            ?: roomInfo.name
                    } else {
                        roomName ?: roomInfo.name
                    }
                    val contactDisplayName = DisplayNameSanitizer.sanitize(rawDisplayName).takeIf { it.isNotBlank() } ?: rawDisplayName
                    val contactAvatarUrl = if (result.isFakeDm) {
                        membersList.find { it.userId == result.contactMxid }?.avatarUrl
                            ?: room.getDirectRoomMember()?.avatarUrl
                            ?: roomInfo.heroes.firstOrNull()?.avatarUrl
                            ?: roomInfo.avatarUrl
                    } else {
                        roomInfo.avatarUrl
                    }

                    var detectedNetwork = result.network
                    if (detectedNetwork == null) {
                        val directMember = room.getDirectRoomMember()
                        if (directMember != null) {
                            detectedNetwork = BeeperNetworkMap.detectNetwork(directMember.userId.value)
                        }
                    }
                    val alias = roomInfo.canonicalAlias
                    if (detectedNetwork == null && alias != null) {
                        detectedNetwork = BeeperNetworkMap.detectNetworkFromIdentifier(alias.value)
                    }
                    val infoName = roomInfo.name
                    if (detectedNetwork == null && infoName != null) {
                        detectedNetwork = BeeperNetworkMap.detectNetworkFromIdentifier(infoName)
                    }
                    if (detectedNetwork == null) {
                        detectedNetwork = BeeperNetworkMap.detectNetworkFromIdentifier(roomId)
                    }

                    val beeperData = BeeperRoomData(
                        network = detectedNetwork ?: existing?.network ?: BeeperNetwork.UNKNOWN,
                        isFakeDm = result.isFakeDm,
                        botMxid = result.botMxid ?: existing?.botMxid,
                        realContactMxid = result.contactMxid ?: existing?.realContactMxid,
                        overrideDisplayName = contactDisplayName ?: existing?.overrideDisplayName,
                        overrideAvatarUrl = contactAvatarUrl ?: existing?.overrideAvatarUrl,
                        networkKey = (detectedNetwork ?: existing?.network)?.name?.lowercase(),
                        fromCache = false
                    )

                    cache[roomId] = beeperData
                    persistTrigger.tryEmit(Unit)
                    _cacheUpdates.tryEmit(roomId)
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to refresh Beeper room data for $roomId")
        }
    }

    // For testing and internal updating
    fun updateCache(roomId: String, data: BeeperRoomData) {
        cache[roomId] = data
        persistTrigger.tryEmit(Unit)
        _cacheUpdates.tryEmit(roomId)
    }
}
