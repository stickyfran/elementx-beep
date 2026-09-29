/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.api

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager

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

    companion object {
        const val WHATSAPP_DEFAULT_PACKAGE = "com.whatsapp"
        const val INSTAGRAM_PIKO_PACKAGE = "com.instagram.android.piko"
        const val INSTAGRAM_DEFAULT_PACKAGE = "com.instagram.android"

        @Volatile
        var current: BeeperAppLauncher? = null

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
                } catch (_: Exception) {}
            }

            // Extract phone digits if available
            val digits = phone?.filter { it.isDigit() }?.takeIf { it.length in 7..15 }
                ?: senderMxid?.let {
                    if (!it.contains("lid-", ignoreCase = true)) {
                        Regex("""(?:whatsapp|w4b)[^:]*?(\d{7,15})""").find(it)?.groupValues?.get(1)
                    } else null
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
                } catch (_: Exception) {}

                try {
                    val directIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$digits")).apply {
                        setPackage("com.whatsapp")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(directIntent)
                    return true
                } catch (_: Exception) {}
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
        ): Boolean {
            current?.let {
                return it.openInstagram(userOrId, senderMxid, null, roomName)
            }

            val target = userOrId?.trim()?.removePrefix("@")?.takeIf { it.isNotEmpty() }
                ?: senderMxid?.let {
                    Regex("""instagram(?:go)?[^:]*?_([^:@]+)(?:@|:|$)""").find(it)?.groupValues?.get(1)?.trim()
                }?.takeIf { it.isNotEmpty() && !it.equals("bot", ignoreCase = true) }
                ?: roomName?.trim()?.removePrefix("@")?.takeIf { it.matches(Regex("""[a-zA-Z0-9._]{1,30}""")) }

            if (!target.isNullOrEmpty()) {
                try {
                    val dmIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://ig.me/m/$target")).apply {
                        component = ComponentName("com.instagram.android.piko", "com.instagram.url.UrlHandlerLauncherActivity")
                        setPackage("com.instagram.android.piko")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(dmIntent)
                    return true
                } catch (_: Exception) {}

                try {
                    val dmIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://ig.me/m/$target")).apply {
                        setPackage("com.instagram.android.piko")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(dmIntent)
                    return true
                } catch (_: Exception) {}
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
    }
}
