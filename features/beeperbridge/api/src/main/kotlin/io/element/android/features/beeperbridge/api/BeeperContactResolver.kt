/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class AndroidContactInfo(
    val contactId: Long,
    val displayName: String,
    val phoneNumber: String? = null,
    val phoneNumbers: List<String> = phoneNumber?.let(::listOf).orEmpty(),
    val birthday: String? = null,
    val photoUri: String? = null,
    val postalAddress: String? = null,
    val email: String? = null,
    val notes: String? = null,
)

interface BeeperContactResolver {
    fun hasContactsPermission(): Boolean
    suspend fun resolveContact(name: String? = null, phone: String? = null): AndroidContactInfo?
    fun resolveContactCached(name: String? = null, phone: String? = null): AndroidContactInfo? = null
    suspend fun searchContacts(query: String, limit: Int = 5): List<AndroidContactInfo> = emptyList()
    fun updateContact(contactId: Long, newName: String? = null, newPhone: String? = null): Boolean = false
    val contactsVersion: StateFlow<Long> get() = MutableStateFlow(0L)
    fun invalidateCache() {}

    companion object {
        var current: BeeperContactResolver? = null
    }
}
