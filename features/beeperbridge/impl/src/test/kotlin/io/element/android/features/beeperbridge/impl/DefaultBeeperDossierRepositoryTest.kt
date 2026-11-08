/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.ContactDossier
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.beeperbridge.test.FakeBeeperMergeRepository
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultBeeperDossierRepositoryTest {
    @Test
    fun `save, lookup by direct room and merged room works`() = runTest {
        val inMemoryDataStoreFactory = FakePreferenceDataStoreFactory()
        val accountDataService = FakeMatrixAccountDataService()
        val mergeRepository = FakeBeeperMergeRepository()

        val repository = DefaultBeeperDossierRepository(
            matrixAccountDataService = accountDataService,
            beeperMergeRepository = mergeRepository,
            preferenceDataStoreFactory = inMemoryDataStoreFactory,
            sessionCoroutineScope = this,
        )

        // Setup a merge linking !wa:room and !ig:room
        val merge = MergedContact(
            id = "merge-bruno",
            displayName = "Bruno",
            roomIds = listOf("!wa:room", "!ig:room"),
        )
        mergeRepository.saveMergedContact(merge)

        val dossier = ContactDossier(
            id = "!wa:room",
            education = "Ingeniería en Informática (UBA)",
            occupation = "Software Engineer",
            location = "Palermo, CABA",
            birthday = "15 de mayo",
            keyEvents = listOf("Se recibió en 2024", "Viaje a Europa en noviembre"),
        )

        val saveResult = repository.saveDossier(dossier)
        assertThat(saveResult.isSuccess).isTrue()

        // Lookup by primary roomId
        val fromWa = repository.getDossierForRoom("!wa:room")
        assertThat(fromWa).isNotNull()
        assertThat(fromWa?.education).isEqualTo("Ingeniería en Informática (UBA)")

        // Lookup by sibling roomId in the merge should resolve the EXACT same unified dossier
        val fromIg = repository.getDossierForRoom("!ig:room")
        assertThat(fromIg).isNotNull()
        assertThat(fromIg?.id).isEqualTo("merge-bruno")
        assertThat(fromIg?.location).isEqualTo("Palermo, CABA")
    }

    @Test
    fun `mergeExtractedFacts combines new facts without overwriting valid existing ones`() = runTest {
        val inMemoryDataStoreFactory = FakePreferenceDataStoreFactory()
        val accountDataService = FakeMatrixAccountDataService()
        val mergeRepository = FakeBeeperMergeRepository()

        val repository = DefaultBeeperDossierRepository(
            matrixAccountDataService = accountDataService,
            beeperMergeRepository = mergeRepository,
            preferenceDataStoreFactory = inMemoryDataStoreFactory,
            sessionCoroutineScope = this,
        )

        val initial = ContactDossier(
            id = "user-1",
            education = "UBA",
            occupation = "Backend Dev",
            keyEvents = listOf("Comenzó nuevo empleo"),
        )
        repository.saveDossier(initial)

        val extracted = ContactDossier(
            id = "user-1",
            location = "Belgrano",
            keyEvents = listOf("Mudanza reciente", "Comenzó nuevo empleo"),
        )

        val mergeResult = repository.mergeExtractedFacts("user-1", extracted)
        assertThat(mergeResult.isSuccess).isTrue()
        val updated = mergeResult.getOrThrow()

        // Preserved previous facts
        assertThat(updated.education).isEqualTo("UBA")
        assertThat(updated.occupation).isEqualTo("Backend Dev")
        // Added new facts
        assertThat(updated.location).isEqualTo("Belgrano")
        // Combined and deduplicated events
        assertThat(updated.keyEvents).containsExactly("Comenzó nuevo empleo", "Mudanza reciente")
    }

    @Test
    fun `syncFromRemote correctly parses JSON from Matrix Account Data`() = runTest {
        val inMemoryDataStoreFactory = FakePreferenceDataStoreFactory()
        val remoteJson = """
            {
                "dossiers": {
                    "!room1:server": {
                        "education": "Medicina",
                        "occupation": "Médica residente",
                        "location": "Córdoba",
                        "birthday": "20 de agosto",
                        "keyEvents": ["Finalizó la residencia"]
                    }
                }
            }
        """.trimIndent()

        val accountDataService = FakeMatrixAccountDataService(
            mapOf("com.beeper.contact_dossiers" to remoteJson)
        )
        val mergeRepository = FakeBeeperMergeRepository()

        val repository = DefaultBeeperDossierRepository(
            matrixAccountDataService = accountDataService,
            beeperMergeRepository = mergeRepository,
            preferenceDataStoreFactory = inMemoryDataStoreFactory,
            sessionCoroutineScope = this,
        )

        repository.syncFromRemote()

        val dossier = repository.getDossier("!room1:server")
        assertThat(dossier).isNotNull()
        assertThat(dossier?.education).isEqualTo("Medicina")
        assertThat(dossier?.location).isEqualTo("Córdoba")
        assertThat(dossier?.keyEvents).containsExactly("Finalizó la residencia")
    }

    private class FakeMatrixAccountDataService(
        initialData: Map<String, String> = emptyMap()
    ) : MatrixAccountDataService(
        matrixClient = io.element.android.libraries.matrix.test.FakeMatrixClient(),
        sessionStore = io.element.android.libraries.sessionstorage.test.InMemorySessionStore(),
        okHttpClient = okhttp3.OkHttpClient()
    ) {
        val data = initialData.toMutableMap()

        override suspend fun getAccountData(type: String): Result<String?> {
            return Result.success(data[type])
        }

        override suspend fun setAccountData(type: String, contentJson: String): Result<Unit> {
            data[type] = contentJson
            return Result.success(Unit)
        }
    }
}
