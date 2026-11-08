/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperContactResolver
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.BeeperMergeSuggestionRepository
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.features.beeperbridge.api.MergeSuggestion
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperMergeSuggestionRepository @Inject constructor(
    private val matrixClient: MatrixClient,
    private val beeperBridgeService: BeeperBridgeService,
    private val beeperMergeRepository: BeeperMergeRepository,
    private val beeperContactResolver: BeeperContactResolver,
    private val scorer: MergeCandidateScorer,
    private val dispatchers: CoroutineDispatchers,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) : BeeperMergeSuggestionRepository {

    private val dataStore = preferenceDataStoreFactory.create("beeper_merge_suggestions")
    private val dismissedKey = stringSetPreferencesKey("dismissed_suggestions")

    private fun pairKey(a: String, b: String): String {
        return if (a < b) "$a:$b" else "$b:$a"
    }

    override suspend fun dismissSuggestion(primaryRoomId: String, candidateRoomId: String): Unit = withContext(dispatchers.io) {
        val key = pairKey(primaryRoomId, candidateRoomId)
        try {
            dataStore.edit { prefs ->
                val current = prefs[dismissedKey]?.toMutableSet() ?: mutableSetOf()
                current.add(key)
                prefs[dismissedKey] = current
            }
        } catch (e: Exception) {
            Timber.e(e, "Error saving dismissed merge suggestion")
        }
    }

    override suspend fun isSuggestionDismissed(primaryRoomId: String, candidateRoomId: String): Boolean = withContext(dispatchers.io) {
        val key = pairKey(primaryRoomId, candidateRoomId)
        try {
            val prefs = dataStore.data.first()
            val dismissed = prefs[dismissedKey] ?: emptySet()
            dismissed.contains(key)
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun getSuggestionForRoom(roomId: String): MergeSuggestion? = withContext(dispatchers.io) {
        try {
            val existingMerge = beeperMergeRepository.getMergeForRoom(roomId)
            if (existingMerge != null && existingMerge.roomIds.size > 1) {
                return@withContext null
            }

            val joinedRoom = matrixClient.getRoom(RoomId(roomId))
            val primaryData = beeperBridgeService.getRoomData(roomId)
            val primaryDisplayName = primaryData?.overrideDisplayName
                ?: joinedRoom?.roomInfoFlow?.value?.name
                ?: ""

            val primaryCandidate = MergeCandidateScorer.CandidateRoom(
                roomId = roomId,
                displayName = primaryDisplayName,
                network = primaryData?.network ?: beeperBridgeService.getNetworkForRoom(roomId),
                realContactMxid = primaryData?.realContactMxid,
                avatarUrl = primaryData?.overrideAvatarUrl ?: joinedRoom?.roomInfoFlow?.value?.avatarUrl,
            )

            val contacts = mutableListOf<AndroidContactInfo>()
            if (beeperContactResolver.hasContactsPermission()) {
                val primaryPhone = primaryCandidate.realContactMxid?.let { PhoneNormalizer.extractDigits(it) }
                if (!primaryPhone.isNullOrBlank()) {
                    beeperContactResolver.resolveContact(phone = primaryPhone)?.let { contacts.add(it) }
                }
                val cleanName = DisplayNameSanitizer.sanitize(primaryCandidate.displayName).trim()
                if (cleanName.isNotBlank() && contacts.none { it.displayName.equals(cleanName, ignoreCase = true) }) {
                    beeperContactResolver.resolveContact(name = cleanName)?.let { contacts.add(it) }
                }
            }

            val allSummaries = matrixClient.roomListService.allRooms.summaries.replayCache.firstOrNull().orEmpty()
            var bestSuggestion: MergeSuggestion? = null

            for (summary in allSummaries) {
                val candidateId = summary.roomId.value
                if (candidateId == roomId) continue

                if (isSuggestionDismissed(roomId, candidateId)) continue

                val candidateMerge = beeperMergeRepository.getMergeForRoom(candidateId)
                if (candidateMerge != null && candidateMerge.roomIds.size > 1) continue

                val candidateData = beeperBridgeService.getRoomData(candidateId)
                val otherCandidate = MergeCandidateScorer.CandidateRoom(
                    roomId = candidateId,
                    displayName = candidateData?.overrideDisplayName ?: summary.info.name ?: candidateId,
                    network = candidateData?.network ?: beeperBridgeService.getNetworkForRoom(candidateId),
                    realContactMxid = candidateData?.realContactMxid,
                    avatarUrl = candidateData?.overrideAvatarUrl ?: summary.info.avatarUrl,
                )

                val candidatePhone = otherCandidate.realContactMxid?.let { PhoneNormalizer.extractDigits(it) }?.takeIf { it.isNotEmpty() }
                if (candidatePhone != null && beeperContactResolver.hasContactsPermission() &&
                    contacts.none { c -> c.phoneNumbers.any { PhoneNormalizer.areSamePhone(it, candidatePhone) } }
                ) {
                    beeperContactResolver.resolveContact(phone = candidatePhone)?.let { contacts.add(it) }
                }

                val suggestion = scorer.score(primaryCandidate, otherCandidate, contacts)
                if (suggestion != null) {
                    if (bestSuggestion == null || suggestion.confidence > bestSuggestion.confidence) {
                        bestSuggestion = suggestion
                    }
                }
            }

            bestSuggestion
        } catch (e: Exception) {
            Timber.w(e, "Error computing merge suggestion for room: $roomId")
            null
        }
    }
}
