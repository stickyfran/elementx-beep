/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.test.FakeBeeperAppLauncher
import org.junit.Test

class BeeperCallInterceptorTest {
    private val fakeLauncher = FakeBeeperAppLauncher()
    private val interceptor = BeeperCallInterceptor(fakeLauncher)

    @Test
    fun `isWhatsAppCallMessage detects standard bridge call message`() {
        val body = "Incoming call. Use the WhatsApp app to answer."
        assertThat(interceptor.isWhatsAppCallMessage(body)).isTrue()
    }

    @Test
    fun `isWhatsAppCallMessage ignores regular messages`() {
        assertThat(interceptor.isWhatsAppCallMessage("Hola cómo estás")).isFalse()
        assertThat(interceptor.isWhatsAppCallMessage(null)).isFalse()
    }

    @Test
    fun `interceptCall launches WhatsApp app for fresh call event`() {
        val now = System.currentTimeMillis()
        val body = "Incoming call. Use the WhatsApp app to answer."
        val result = interceptor.interceptCall(body, now - 5_000L) // 5s ago

        assertThat(result).isTrue()
        assertThat(fakeLauncher.launchedWhatsAppAppCalls).isEqualTo(1)
        assertThat(fakeLauncher.lastWakeScreen).isTrue()
    }

    @Test
    fun `interceptCall ignores stale call event older than 45 seconds`() {
        val now = System.currentTimeMillis()
        val body = "Incoming call. Use the WhatsApp app to answer."
        val result = interceptor.interceptCall(body, now - 60_000L) // 60s ago

        assertThat(result).isFalse()
        assertThat(fakeLauncher.launchedWhatsAppAppCalls).isEqualTo(0)
    }
}
