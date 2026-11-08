/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import kotlinx.coroutines.flow.StateFlow

interface BeeperDossierRepository {
    /**
     * Observable state flow of all dossiers keyed by contact/merge ID or room ID.
     */
    val dossiersFlow: StateFlow<Map<String, ContactDossier>>

    /**
     * Retrieve the dossier for a specific ID.
     */
    suspend fun getDossier(id: String): ContactDossier?

    /**
     * Retrieve the dossier associated with a roomId (resolving merged contact if present).
     */
    suspend fun getDossierForRoom(roomId: String): ContactDossier?

    /**
     * Save or update an existing dossier.
     */
    suspend fun saveDossier(dossier: ContactDossier): Result<Unit>

    /**
     * Merge freshly extracted facts into an existing dossier.
     */
    suspend fun mergeExtractedFacts(id: String, extracted: ContactDossier): Result<ContactDossier>

    /**
     * Delete a dossier by its ID.
     */
    suspend fun deleteDossier(id: String): Result<Unit>

    /**
     * Sync dossiers from Matrix Account Data.
     */
    suspend fun syncFromRemote(): Result<Unit>
}
