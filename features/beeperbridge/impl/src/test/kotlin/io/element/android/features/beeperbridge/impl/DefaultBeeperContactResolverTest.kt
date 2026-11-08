/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DefaultBeeperContactResolverTest {

    @Test
    fun `when permission is not granted, hasContactsPermission returns false`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = DefaultBeeperContactResolver(
            context = context,
            appCoroutineScope = this,
            dispatchers = testCoroutineDispatchers(),
        )

        assertThat(resolver.hasContactsPermission()).isFalse()
        assertThat(resolver.resolveContact("Alice", "+5491112345678")).isNull()
        assertThat(resolver.searchContacts("Alice")).isEmpty()
    }

    @Test
    fun `invalidateCache updates contactsVersion timestamp`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = DefaultBeeperContactResolver(
            context = context,
            appCoroutineScope = this,
            dispatchers = testCoroutineDispatchers(),
        )

        val initialVersion = resolver.contactsVersion.value
        assertThat(initialVersion).isEqualTo(0L)

        resolver.invalidateCache()
        val newVersion = resolver.contactsVersion.value
        assertThat(newVersion).isGreaterThan(0L)
    }

    @Test
    fun `searchContacts with blank query returns emptyList`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = DefaultBeeperContactResolver(
            context = context,
            appCoroutineScope = this,
            dispatchers = testCoroutineDispatchers(),
        )

        assertThat(resolver.searchContacts("   ")).isEmpty()
    }
}
