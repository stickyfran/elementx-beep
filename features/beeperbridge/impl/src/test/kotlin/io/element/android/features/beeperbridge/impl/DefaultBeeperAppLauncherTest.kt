/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DefaultBeeperAppLauncherTest {
    @Test
    fun `extractWhatsAppPhone extracts digits from phone parameter`() {
        val result = DefaultBeeperAppLauncher.extractWhatsAppPhone("+54 9 11 6857-3433", null)
        assertThat(result).isEqualTo("5491168573433")
    }

    @Test
    fun `extractWhatsAppPhone extracts digits from WhatsApp sender MXID`() {
        val result = DefaultBeeperAppLauncher.extractWhatsAppPhone(null, "@whatsapp_5491168573433:francomusco.duckdns.org")
        assertThat(result).isEqualTo("5491168573433")
    }

    @Test
    fun `extractWhatsAppPhone prefers explicit phone over MXID`() {
        val result = DefaultBeeperAppLauncher.extractWhatsAppPhone("+1 234 567 8901", "@whatsapp_5491168573433:server")
        assertThat(result).isEqualTo("12345678901")
    }

    @Test
    fun `extractWhatsAppPhone returns null for invalid inputs`() {
        assertThat(DefaultBeeperAppLauncher.extractWhatsAppPhone(null, null)).isNull()
        assertThat(DefaultBeeperAppLauncher.extractWhatsAppPhone("", "")).isNull()
        assertThat(DefaultBeeperAppLauncher.extractWhatsAppPhone("123", null)).isNull() // Too short
    }

    @Test
    fun `extractInstagramUserOrId extracts username from user parameter`() {
        val result = DefaultBeeperAppLauncher.extractInstagramUserOrId("@frxnhernandez", null)
        assertThat(result).isEqualTo("frxnhernandez")
    }

    @Test
    fun `extractInstagramUserOrId extracts numeric ID from Instagram sender MXID`() {
        val result = DefaultBeeperAppLauncher.extractInstagramUserOrId(null, "@instagram_110182807049198:francomusco.duckdns.org")
        assertThat(result).isEqualTo("110182807049198")
    }

    @Test
    fun `extractInstagramUserOrId extracts username from Instagram sender MXID`() {
        val result = DefaultBeeperAppLauncher.extractInstagramUserOrId(null, "@instagram_johndoe:server.org")
        assertThat(result).isEqualTo("johndoe")
    }

    @Test
    fun `extractInstagramUserOrId extracts numeric ID from Meta sender MXID`() {
        val result = io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUserOrId(null, "@meta_1784140123456:server.org")
        assertThat(result).isEqualTo("1784140123456")
    }

    @Test
    fun `extractInstagramUsernameOnly ignores numeric ID and extracts handle from topic`() {
        val numericOnly = io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUsernameOnly(
            senderMxid = "@instagram_110182807049198:server.org",
            roomName = "Lucas",
            topic = "Instagram DM (@lucas.ok)",
        )
        assertThat(numericOnly).isEqualTo("lucas.ok")
    }

    @Test
    fun `extractInstagramUserOrId returns null when inputs are empty`() {
        assertThat(DefaultBeeperAppLauncher.extractInstagramUserOrId(null, null)).isNull()
        assertThat(DefaultBeeperAppLauncher.extractInstagramUserOrId("", "")).isNull()
    }
}
