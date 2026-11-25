/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperContactResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeBeeperContactResolver : BeeperContactResolver {
    var hasPermission: Boolean = true
    var contactToReturn: AndroidContactInfo? = null
    var contactsToReturnForSearch: List<AndroidContactInfo> = emptyList()
    val contactsVersionFlow = MutableStateFlow(0L)
    override val contactsVersion: StateFlow<Long> get() = contactsVersionFlow
    var invalidateCacheCallCount = 0

    override fun hasContactsPermission(): Boolean = hasPermission

    override suspend fun resolveContact(name: String?, phone: String?): AndroidContactInfo? {
        return contactToReturn
    }

    override suspend fun searchContacts(query: String, limit: Int): List<AndroidContactInfo> {
        if (!hasPermission) return emptyList()
        return contactsToReturnForSearch.take(limit)
    }

    override fun updateContact(contactId: Long, newName: String?, newPhone: String?): Boolean = true

    override fun invalidateCache() {
        invalidateCacheCallCount++
        contactsVersionFlow.value = System.currentTimeMillis()
    }
}

