/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.api

import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.ContactsContract

interface BeeperAppLauncher {
    fun openWhatsApp(
        phone: String? = null,
        senderMxid: String? = null,
        roomId: String? = null,
        roomName: String? = null,
        wakeScreen: Boolean = false,
    ): Boolean

    fun openInstagram(
        userOrId: String? = null,
        senderMxid: String? = null,
        roomId: String? = null,
        roomName: String? = null,
    ): Boolean

    fun launchWhatsAppApp(wakeScreen: Boolean = true): Boolean

    fun launchInstagramApp(wakeScreen: Boolean = true): Boolean = false

    fun callWhatsAppVoice(phone: String): Boolean = openWhatsApp(phone = phone)

    fun callWhatsAppVideo(phone: String): Boolean = openWhatsApp(phone = phone)

    fun dialPhoneNumber(phone: String): Boolean

    fun openSystemContact(contactId: Long): Boolean

    fun openMap(address: String): Boolean

    companion object {
        const val WHATSAPP_DEFAULT_PACKAGE = "com.whatsapp"
        const val INSTAGRAM_PIKO_PACKAGE = "com.instagram.android.piko"
        const val INSTAGRAM_DEFAULT_PACKAGE = "com.instagram.android"

        @Volatile
        var current: BeeperAppLauncher? = null

        fun extractWhatsAppPhone(phone: String? = null, senderMxid: String? = null, roomName: String? = null): String? {
            return phone?.filter { it.isDigit() }?.takeIf { it.length in 7..16 }
                ?: senderMxid?.let {
                    if (!it.contains("lid-", ignoreCase = true)) {
                        Regex("""(?:whatsapp|w4b)[^:]*?(\d{7,16})""").find(it)?.groupValues?.get(1)
                    } else {
                        null
                    }
                }
                ?: roomName?.filter { it.isDigit() }?.takeIf { it.length in 8..16 }
        }

        fun extractInstagramUserOrId(userOrId: String? = null, senderMxid: String? = null, roomName: String? = null): String? {
            // 1. Direct explicit user/handle
            userOrId?.trim()?.let { u ->
                val handle = extractHandleFromText(u, allowBareHandle = true)
                if (handle != null) return handle
            }

            // 2. Check roomName / displayName for (@handle) or @handle pattern
            roomName?.let { name ->
                val handle = extractHandleFromText(name, allowBareHandle = false)
                if (handle != null) return handle
            }

            // 3. Check senderMxid (may be username OR numeric fbid from mautrix-meta)
            senderMxid?.let { mxid ->
                val localPart = Regex("""(?:instagram(?:go)?|meta)[^:]*?_([^:@]+)(?:@|:|$)""", RegexOption.IGNORE_CASE)
                    .find(mxid)?.groupValues?.get(1)?.trim()
                if (localPart != null && !localPart.equals("bot", ignoreCase = true)) {
                    return localPart.removePrefix("@")
                }
            }

            return null
        }

        fun extractInstagramUsernameOnly(
            userOrId: String? = null,
            senderMxid: String? = null,
            roomName: String? = null,
            topic: String? = null,
        ): String? {
            userOrId?.trim()?.let { u ->
                val handle = extractHandleFromText(u, allowBareHandle = true)
                if (handle != null && !handle.all { it.isDigit() }) return handle
            }
            roomName?.let { name ->
                val handle = extractHandleFromText(name, allowBareHandle = false)
                if (handle != null && !handle.all { it.isDigit() }) return handle
            }
            topic?.let { t ->
                Regex("""instagram\.com/([a-zA-Z0-9._]{1,30})""", RegexOption.IGNORE_CASE)
                    .find(t)?.groupValues?.get(1)
                    ?.takeIf { !it.equals("p", ignoreCase = true) && !it.equals("reel", ignoreCase = true) && !it.all { ch -> ch.isDigit() } }
                    ?.let { return it }
                val handle = extractHandleFromText(t, allowBareHandle = false)
                if (handle != null && !handle.all { it.isDigit() }) return handle
            }
            senderMxid?.let { mxid ->
                val localPart = Regex("""(?:instagram(?:go)?|meta)[^:]*?_([^:@]+)(?:@|:|$)""", RegexOption.IGNORE_CASE)
                    .find(mxid)?.groupValues?.get(1)?.trim()
                if (localPart != null && !localPart.equals("bot", ignoreCase = true) && !localPart.all { it.isDigit() }) {
                    return localPart.removePrefix("@")
                }
            }
            return null
        }

        private fun extractHandleFromText(text: String, allowBareHandle: Boolean): String? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            // Match (@handle) e.g. "Lucas Merino (@lucas.merino)"
            val parenthesized = Regex("""\(@([a-zA-Z0-9._]{1,30})\)""").find(trimmed)?.groupValues?.get(1)
            if (parenthesized != null) return parenthesized
            // Match @handle e.g. "Lucas Merino @lucas.merino"
            val withAt = Regex("""@([a-zA-Z0-9._]{1,30})""").find(trimmed)?.groupValues?.get(1)
            if (withAt != null) return withAt
            // Match entire string if valid handle without spaces and not pure digits
            if (allowBareHandle && trimmed.matches(Regex("""[a-zA-Z0-9._]{1,30}""")) && !trimmed.all { it.isDigit() }) {
                return trimmed.removePrefix("@")
            }
            return null
        }

        fun launchWhatsApp(
            context: Context,
            phone: String? = null,
            senderMxid: String? = null,
            roomName: String? = null,
            wakeScreen: Boolean = false,
        ): Boolean {
            current?.let {
                return it.openWhatsApp(phone, senderMxid, null, roomName, wakeScreen)
            }

            if (wakeScreen) {
                try {
                    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    @Suppress("DEPRECATION")
                    powerManager?.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                        "elementxbeep:whatsapp_wake"
                    )?.acquire(10000L)
                } catch (_: Exception) {
                    }
            }

            // Extract phone digits if available
            val digits = phone?.filter { it.isDigit() }?.takeIf { it.length in 7..15 }
                ?: senderMxid?.let {
                    if (!it.contains("lid-", ignoreCase = true)) {
                        Regex("""(?:whatsapp|w4b)[^:]*?(\d{7,15})""").find(it)?.groupValues?.get(1)
                    } else {
                        null
                    }
                }
                ?: roomName?.filter { it.isDigit() }?.takeIf { it.length in 8..15 }

            if (!digits.isNullOrEmpty()) {
                try {
                    val directIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digits")).apply {
                        component = ComponentName("com.whatsapp", "com.whatsapp.TextAndDirectChatDeepLink")
                        setPackage("com.whatsapp")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(directIntent)
                    return true
                } catch (_: Exception) {
                    }

                try {
                    val directIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digits")).apply {
                        setPackage("com.whatsapp")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(directIntent)
                    return true
                } catch (_: Exception) {
                    }
            }

            return try {
                val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName("com.whatsapp", "com.whatsapp.Main")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                context.startActivity(mainIntent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun launchInstagram(
            context: Context,
            userOrId: String? = null,
            senderMxid: String? = null,
            roomName: String? = null,
            wakeScreen: Boolean = false,
        ): Boolean {
            if (wakeScreen) {
                try {
                    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    @Suppress("DEPRECATION")
                    powerManager?.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                        "elementxbeep:instagram_wake"
                    )?.acquire(10000L)
                } catch (_: Exception) {
                }
            }
            if (!wakeScreen) {
                current?.let {
                    return it.openInstagram(userOrId, senderMxid, null, roomName)
                }
            } else if (userOrId == null && senderMxid == null && roomName == null) {
                current?.let {
                    return it.launchInstagramApp(wakeScreen = true)
                }
            }

            val target = userOrId?.trim()?.removePrefix("@")?.takeIf { it.isNotEmpty() }
                ?: senderMxid?.let {
                    Regex("""instagram(?:go)?[^:]*?_([^:@]+)(?:@|:|$)""").find(it)?.groupValues?.get(1)?.trim()
                }?.takeIf { it.isNotEmpty() && !it.equals("bot", ignoreCase = true) }
                ?: roomName?.trim()?.removePrefix("@")?.takeIf { it.matches(Regex("""[a-zA-Z0-9._]{1,30}""")) }

            if (!target.isNullOrEmpty()) {
                try {
                    val profileIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/_u/$target")).apply {
                        setPackage("com.instagram.android.piko")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(profileIntent)
                    return true
                } catch (_: Exception) {
                }
            }

            return try {
                val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName("com.instagram.android.piko", "com.instagram.android.activity.MainTabActivity")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                context.startActivity(mainIntent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun dialPhoneNumber(context: Context, phone: String): Boolean {
            current?.let {
                return it.dialPhoneNumber(phone)
            }
            val clean = phone.filter { it.isDigit() || it == '+' }
            if (clean.isBlank()) return false
            return try {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun openSystemContact(context: Context, contactId: Long): Boolean {
            current?.let {
                return it.openSystemContact(contactId)
            }
            if (contactId <= 0) return false
            return try {
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun openMap(context: Context, address: String): Boolean {
            current?.let {
                return it.openMap(address)
            }
            val sanitized = address.replace("\n", ", ").replace("\r", " ").trim()
            if (sanitized.isBlank()) return false
            return try {
                val uri = Uri.parse("geo:0,0?q=${Uri.encode(sanitized)}")
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
