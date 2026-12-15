/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperRoomData
import io.element.android.libraries.matrix.test.AN_AVATAR_URL
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultBeeperBridgeServiceTest {
    @Test
    fun `persists avatar and displayName across instances and does not clobber with bare cache entry`() = runTest {
        val delegate = FakePreferenceDataStoreFactory()
        val stores = mutableMapOf<String, DataStore<Preferences>>()
        val sharedDataStoreFactory = object : PreferenceDataStoreFactory {
            override fun create(name: String): DataStore<Preferences> {
                return stores.getOrPut(name) { delegate.create(name) }
            }
        }
        val accountDataService = FakeAccountDataService()
        val detector = BridgedDmDetector()

        val service1 = DefaultBeeperBridgeService(
            matrixClient = FakeMatrixClient(),
            bridgedDmDetector = detector,
            matrixAccountDataService = accountDataService,
            preferenceDataStoreFactory = sharedDataStoreFactory,
            sessionCoroutineScope = backgroundScope,
        )
        runCurrent()

        service1.setRoomData(
            roomId = A_ROOM_ID.value,
            data = BeeperRoomData(
                network = BeeperNetwork.WHATSAPP,
                isFakeDm = true,
                overrideDisplayName = "Cimarron",
                overrideAvatarUrl = AN_AVATAR_URL,
                networkKey = "whatsapp",
                fromCache = false,
            ),
        )

        // A bare cached entry without avatar/displayName must NOT clobber the known avatar
        service1.setRoomData(
            roomId = A_ROOM_ID.value,
            data = BeeperRoomData(
                network = BeeperNetwork.WHATSAPP,
                isFakeDm = true,
                networkKey = "whatsapp",
                fromCache = true,
            ),
        )
        val afterMerge = service1.getRoomData(A_ROOM_ID.value)
        assertThat(afterMerge?.overrideAvatarUrl).isEqualTo(AN_AVATAR_URL)
        assertThat(afterMerge?.overrideDisplayName).isEqualTo("Cimarron")

        // Advance past the 500ms debounce and wait for DataStore IO write
        advanceTimeBy(600)
        runCurrent()
        val key = stringPreferencesKey("room_metadata_json")
        val store = sharedDataStoreFactory.create("beeper_room_metadata_cache")
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (store.data.first()[key] != null) return@withContext
                delay(25)
            }
        }

        // New instance simulating app close & reopen
        val service2 = DefaultBeeperBridgeService(
            matrixClient = FakeMatrixClient(),
            bridgedDmDetector = detector,
            matrixAccountDataService = accountDataService,
            preferenceDataStoreFactory = sharedDataStoreFactory,
            sessionCoroutineScope = backgroundScope,
        )
        runCurrent()

        val restored = service2.getRoomData(A_ROOM_ID.value)
        assertThat(restored).isNotNull()
        assertThat(restored?.network).isEqualTo(BeeperNetwork.WHATSAPP)
        assertThat(restored?.overrideAvatarUrl).isEqualTo(AN_AVATAR_URL)
        assertThat(restored?.overrideDisplayName).isEqualTo("Cimarron")
        assertThat(restored?.isFakeDm).isTrue()
    }

    private class FakeAccountDataService : MatrixAccountDataService(
        matrixClient = FakeMatrixClient(),
        sessionStore = io.element.android.libraries.sessionstorage.test.InMemorySessionStore(),
        okHttpClient = okhttp3.OkHttpClient(),
    ) {
        override suspend fun getAccountData(type: String): Result<String?> = Result.success(null)
        override suspend fun setAccountData(type: String, contentJson: String): Result<Unit> = Result.success(Unit)
    }
}
