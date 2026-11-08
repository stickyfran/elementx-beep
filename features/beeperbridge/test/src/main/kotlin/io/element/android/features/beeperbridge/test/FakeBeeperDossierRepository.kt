/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.BeeperDossierRepository
import io.element.android.features.beeperbridge.api.ContactDossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeBeeperDossierRepository : BeeperDossierRepository {
    private val dossiersFlowInternal = MutableStateFlow<Map<String, ContactDossier>>(emptyMap())
    override val dossiersFlow: StateFlow<Map<String, ContactDossier>> = dossiersFlowInternal.asStateFlow()

    override suspend fun getDossier(id: String): ContactDossier? = dossiersFlowInternal.value[id]

    override suspend fun getDossierForRoom(roomId: String): ContactDossier? = dossiersFlowInternal.value[roomId]

    override suspend fun saveDossier(dossier: ContactDossier): Result<Unit> {
        val updated = dossiersFlowInternal.value.toMutableMap()
        updated[dossier.id] = dossier
        dossiersFlowInternal.value = updated
        return Result.success(Unit)
    }

    override suspend fun mergeExtractedFacts(id: String, extracted: ContactDossier): Result<ContactDossier> {
        val existing = dossiersFlowInternal.value[id]
        val combinedEvents = (existing?.keyEvents.orEmpty() + extracted.keyEvents).distinct()
        val merged = ContactDossier(
            id = id,
            education = extracted.education ?: existing?.education,
            occupation = extracted.occupation ?: existing?.occupation,
            location = extracted.location ?: existing?.location,
            birthday = extracted.birthday ?: existing?.birthday,
            keyEvents = combinedEvents,
        )
        val updated = dossiersFlowInternal.value.toMutableMap()
        updated[id] = merged
        dossiersFlowInternal.value = updated
        return Result.success(merged)
    }

    override suspend fun deleteDossier(id: String): Result<Unit> {
        val updated = dossiersFlowInternal.value.toMutableMap()
        updated.remove(id)
        dossiersFlowInternal.value = updated
        return Result.success(Unit)
    }

    override suspend fun syncFromRemote(): Result<Unit> = Result.success(Unit)

    fun emitDossiers(dossiers: Map<String, ContactDossier>) {
        dossiersFlowInternal.value = dossiers
    }
}
