/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.BeeperAppLauncher

class FakeBeeperAppLauncher : BeeperAppLauncher {
    var openedWhatsAppCalls = 0
    var lastOpenedPhone: String? = null
    var lastOpenedWhatsAppSenderMxid: String? = null
    var lastOpenedWhatsAppRoomName: String? = null

    var openedInstagramCalls = 0
    var lastOpenedUserOrId: String? = null
    var lastOpenedInstagramSenderMxid: String? = null
    var lastOpenedInstagramRoomName: String? = null

    var launchedWhatsAppAppCalls = 0
    var launchedInstagramAppCalls = 0
    var lastWakeScreen: Boolean? = null

    override fun openWhatsApp(
        phone: String?,
        senderMxid: String?,
        roomId: String?,
        roomName: String?,
        wakeScreen: Boolean,
    ): Boolean {
        openedWhatsAppCalls++
        lastOpenedPhone = phone
        lastOpenedWhatsAppSenderMxid = senderMxid
        lastOpenedWhatsAppRoomName = roomName
        lastWakeScreen = wakeScreen
        return true
    }

    override fun openInstagram(
        userOrId: String?,
        senderMxid: String?,
        roomId: String?,
        roomName: String?,
    ): Boolean {
        openedInstagramCalls++
        lastOpenedUserOrId = userOrId
        lastOpenedInstagramSenderMxid = senderMxid
        lastOpenedInstagramRoomName = roomName
        return true
    }

    override fun launchWhatsAppApp(wakeScreen: Boolean): Boolean {
        launchedWhatsAppAppCalls++
        lastWakeScreen = wakeScreen
        return true
    }

    override fun launchInstagramApp(wakeScreen: Boolean): Boolean {
        launchedInstagramAppCalls++
        lastWakeScreen = wakeScreen
        return true
    }

    var dialedPhoneNumbers = mutableListOf<String>()
    override fun dialPhoneNumber(phone: String): Boolean {
        dialedPhoneNumbers.add(phone)
        return true
    }

    var openedSystemContactIds = mutableListOf<Long>()
    override fun openSystemContact(contactId: Long): Boolean {
        openedSystemContactIds.add(contactId)
        return true
    }

    var openedMapAddresses = mutableListOf<String>()
    override fun openMap(address: String): Boolean {
        openedMapAddresses.add(address)
        return true
    }
}
