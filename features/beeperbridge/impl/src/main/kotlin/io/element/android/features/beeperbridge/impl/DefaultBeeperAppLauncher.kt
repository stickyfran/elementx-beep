/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl

import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.ContactsContract
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.libraries.di.annotations.ApplicationContext
import timber.log.Timber

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultBeeperAppLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
) : BeeperAppLauncher {
    init {
        BeeperAppLauncher.current = this
        Timber.i("DefaultBeeperAppLauncher initialized and registered to BeeperAppLauncher.current")
    }

    override fun openWhatsApp(
        phone: String?,
        senderMxid: String?,
        roomId: String?,
        roomName: String?,
        wakeScreen: Boolean,
    ): Boolean {
        return Companion.openWhatsApp(context, phone, senderMxid, roomName, wakeScreen)
    }

    override fun openInstagram(
        userOrId: String?,
        senderMxid: String?,
        roomId: String?,
        roomName: String?,
    ): Boolean {
        return Companion.openInstagram(context, userOrId, senderMxid, roomName)
    }

    override fun launchWhatsAppApp(wakeScreen: Boolean): Boolean {
        return Companion.launchWhatsAppApp(context, wakeScreen)
    }

    override fun launchInstagramApp(wakeScreen: Boolean): Boolean {
        return Companion.launchInstagram(context, wakeScreen = wakeScreen)
    }

    override fun callWhatsAppVoice(phone: String): Boolean {
        if (phone.isBlank()) return openWhatsApp(phone = null)
        return Companion.callWhatsAppViaContacts(context, phone, video = false)
            || openWhatsApp(phone = phone)
            || dialPhoneNumber(phone)
    }

    override fun callWhatsAppVideo(phone: String): Boolean {
        if (phone.isBlank()) return openWhatsApp(phone = null)
        return Companion.callWhatsAppViaContacts(context, phone, video = true)
            || openWhatsApp(phone = phone)
    }

    override fun dialPhoneNumber(phone: String): Boolean {
        val clean = phone.filter { it.isDigit() || it == '+' }
        if (clean.isBlank()) return false
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperAppLauncher: Failed to dial phone")
            false
        }
    }

    override fun openSystemContact(contactId: Long): Boolean {
        if (contactId <= 0) return false
        return try {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperAppLauncher: Failed to open system contact")
            false
        }
    }

    override fun openMap(address: String): Boolean {
        val sanitized = address.replace("\n", ", ").replace("\r", " ").trim()
        if (sanitized.isBlank()) return false
        return try {
            val uri = Uri.parse("geo:0,0?q=${Uri.encode(sanitized)}")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperAppLauncher: Failed to open map for address: $address")
            false
        }
    }

    companion object {
        private val WHATSAPP_PACKAGES = listOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.gbwhatsapp",
            "com.yowhatsapp",
            "com.aerowhatsapp",
            "com.fmwhatsapp",
        )

        private val INSTAGRAM_PACKAGES = listOf(
            "com.instagram.android.piko",
            "com.instagram.android",
        )

        private val WHATSAPP_PHONE_REGEX = Regex("""(?:whatsapp|w4b)[^:]*?(\d{7,16})""", RegexOption.IGNORE_CASE)
        private val INSTAGRAM_ID_REGEX = Regex("""(?:instagram(?:go)?|meta)[^:]*?_([^:@]+)(?:@|:|$)""", RegexOption.IGNORE_CASE)

        private const val ACTIVITY_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED

        fun extractWhatsAppPhone(phone: String? = null, senderMxid: String? = null, roomName: String? = null): String? {
            if (!phone.isNullOrBlank()) {
                val clean = phone.filter { it.isDigit() }
                if (clean.length in 7..16) return clean
            }
            if (!senderMxid.isNullOrBlank()) {
                if (!senderMxid.contains("lid-", ignoreCase = true)) {
                    val match = WHATSAPP_PHONE_REGEX.find(senderMxid)
                    if (match != null) {
                        val digits = match.groupValues[1]
                        if (digits.length in 7..16) {
                            return digits
                        }
                    }
                }
            }
            if (!roomName.isNullOrBlank()) {
                val clean = roomName.filter { it.isDigit() }
                if (clean.length in 8..16) {
                    return clean
                }
                // When contact is addressed via WhatsApp LID, match room display name in contact resolver
                val resolvedContact = io.element.android.features.beeperbridge.api.BeeperContactResolver.current?.resolveContactCached(name = roomName)
                val resolvedPhone = resolvedContact?.phoneNumber ?: resolvedContact?.phoneNumbers?.firstOrNull()
                if (!resolvedPhone.isNullOrBlank()) {
                    val cleanResolved = resolvedPhone.filter { it.isDigit() }
                    if (cleanResolved.length in 7..16) {
                        return cleanResolved
                    }
                }
            }
            return null
        }

        fun extractInstagramUserOrId(userOrId: String? = null, senderMxid: String? = null, roomName: String? = null): String? {
            if (!userOrId.isNullOrBlank()) {
                val clean = userOrId.trim().removePrefix("@")
                if (clean.isNotEmpty() && !DisplayNameSanitizer.isNetworkIndicator(clean)) return clean
            }
            if (!senderMxid.isNullOrBlank()) {
                val match = INSTAGRAM_ID_REGEX.find(senderMxid)
                if (match != null) {
                    val candidate = match.groupValues[1].trim()
                    if (candidate.isNotEmpty() && !candidate.equals("bot", ignoreCase = true)) {
                        return candidate
                    }
                }
            }
            if (!roomName.isNullOrBlank()) {
                val trimmed = roomName.trim()
                val parenthesized = Regex("""\(@([a-zA-Z0-9._]{1,30})\)""").find(trimmed)?.groupValues?.get(1)
                if (parenthesized != null && !DisplayNameSanitizer.isNetworkIndicator(parenthesized)) {
                    return parenthesized
                }
                if (trimmed.startsWith("@")) {
                    val clean = trimmed.removePrefix("@")
                    if (clean.matches(Regex("""[a-zA-Z0-9._]{1,30}""")) && !DisplayNameSanitizer.isNetworkIndicator(clean)) {
                        return clean
                    }
                }
            }
            return null
        }

        fun openWhatsApp(
            context: Context,
            phone: String? = null,
            senderMxid: String? = null,
            roomName: String? = null,
            wakeScreen: Boolean = false,
        ): Boolean {
            if (wakeScreen) {
                wakeDeviceScreen(context)
            }

            val cleanPhone = extractWhatsAppPhone(phone, senderMxid, roomName)
            if (!cleanPhone.isNullOrEmpty()) {
                // 1. Try explicit direct chat component on com.whatsapp (works even when suspended/deep sleeping)
                try {
                    val explicitDirectIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$cleanPhone")).apply {
                        component = ComponentName("com.whatsapp", "com.whatsapp.TextAndDirectChatDeepLink")
                        setPackage("com.whatsapp")
                        addFlags(ACTIVITY_FLAGS)
                    }
                    context.startActivity(explicitDirectIntent)
                    Timber.d("BeeperAppLauncher: Opened WhatsApp direct chat via TextAndDirectChatDeepLink for $cleanPhone")
                    return true
                } catch (e: Exception) {
                    Timber.d("BeeperAppLauncher: TextAndDirectChatDeepLink failed: ${e.message}")
                }

                // 2. Try explicit com.whatsapp.Main with send URI
                try {
                    val explicitMainIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=$cleanPhone")).apply {
                        component = ComponentName("com.whatsapp", "com.whatsapp.Main")
                        setPackage("com.whatsapp")
                        addFlags(ACTIVITY_FLAGS)
                    }
                    context.startActivity(explicitMainIntent)
                    Timber.d("BeeperAppLauncher: Opened WhatsApp direct chat via com.whatsapp.Main for $cleanPhone")
                    return true
                } catch (e: Exception) {
                    Timber.d("BeeperAppLauncher: com.whatsapp.Main with send URI failed: ${e.message}")
                }

                val uris = listOf(
                    Uri.parse("whatsapp://send?phone=$cleanPhone"),
                    Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone"),
                    Uri.parse("https://wa.me/$cleanPhone"),
                )

                for (uri in uris) {
                    for (pkg in WHATSAPP_PACKAGES) {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(ACTIVITY_FLAGS)
                                setPackage(pkg)
                            }
                            context.startActivity(intent)
                            Timber.d("BeeperAppLauncher: Opened WhatsApp for contact using package $pkg")
                            return true
                        } catch (_: Exception) {
                        }
                    }

                    try {
                        val genericIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(ACTIVITY_FLAGS)
                        }
                        context.startActivity(genericIntent)
                        Timber.d("BeeperAppLauncher: Opened WhatsApp for contact using generic ACTION_VIEW")
                        return true
                    } catch (_: Exception) {
                    }
                }
            }

            // Fallback: start WhatsApp main process directly
            return launchWhatsAppApp(context, wakeScreen = false)
        }

        fun openInstagram(
            context: Context,
            userOrId: String? = null,
            senderMxid: String? = null,
            roomName: String? = null,
        ): Boolean {
            val target = extractInstagramUserOrId(userOrId, senderMxid, roomName)
            if (!target.isNullOrEmpty()) {
                val isNumeric = target.all { it.isDigit() }

                // 1. Prioritize direct profile/user deep links (https://instagram.com/_u/$target)
                // over ig.me/m/ which Instagram Piko's UrlHandlerLauncherActivity often drops back to MainTabActivity.
                val uris = if (isNumeric) {
                    listOf(
                        Uri.parse("instagram://user?user_id=$target"),
                        Uri.parse("https://instagram.com/_u/$target"),
                        Uri.parse("https://ig.me/m/$target"),
                    )
                } else {
                    listOf(
                        Uri.parse("https://instagram.com/_u/$target"),
                        Uri.parse("instagram://user?username=$target"),
                        Uri.parse("https://www.instagram.com/$target/"),
                    )
                }

                for (pkg in INSTAGRAM_PACKAGES) {
                    for (uri in uris) {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                setPackage(pkg)
                            }
                            context.startActivity(intent)
                            Timber.d("BeeperAppLauncher: Opened Instagram target $target ($uri) with package $pkg")
                            return true
                        } catch (_: Exception) {
                        }
                    }
                }

                for (uri in uris) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(ACTIVITY_FLAGS)
                        }
                        context.startActivity(intent)
                        Timber.d("BeeperAppLauncher: Opened Instagram target $target with generic intent")
                        return true
                    } catch (_: Exception) {
                    }
                }
            }

            // Fallback: Launch Instagram app main activity explicitly (prioritizing com.instagram.android.piko)
            try {
                val pikoMain = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName("com.instagram.android.piko", "com.instagram.android.activity.MainTabActivity")
                    addFlags(ACTIVITY_FLAGS)
                }
                context.startActivity(pikoMain)
                Timber.d("BeeperAppLauncher: Launched com.instagram.android.piko main activity")
                return true
            } catch (e: Exception) {
                Timber.d("BeeperAppLauncher: Failed to launch Piko main activity: ${e.message}")
            }

            try {
                val stdMain = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName("com.instagram.android", "com.instagram.mainactivity.MainActivity")
                    addFlags(ACTIVITY_FLAGS)
                }
                context.startActivity(stdMain)
                Timber.d("BeeperAppLauncher: Launched standard Instagram main activity")
                return true
            } catch (_: Exception) {
            }

            val pm = context.packageManager
            for (pkg in INSTAGRAM_PACKAGES) {
                try {
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        launchIntent.addFlags(ACTIVITY_FLAGS)
                        context.startActivity(launchIntent)
                        Timber.d("BeeperAppLauncher: Launched Instagram app using package $pkg")
                        return true
                    }
                } catch (_: Exception) {
                }
            }

            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com")).apply {
                    addFlags(ACTIVITY_FLAGS)
                }
                context.startActivity(fallbackIntent)
                return true
            } catch (e: Exception) {
                Timber.w(e, "BeeperAppLauncher: Failed to launch Instagram fallback")
                return false
            }
        }

        fun launchWhatsAppApp(context: Context, wakeScreen: Boolean = true): Boolean {
            if (wakeScreen) {
                wakeDeviceScreen(context)
            }

            // 1. Explicit launcher for com.whatsapp (calls process even when suspended/disabled-until-used)
            try {
                val explicitIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName("com.whatsapp", "com.whatsapp.Main")
                    addFlags(ACTIVITY_FLAGS)
                }
                context.startActivity(explicitIntent)
                Timber.d("BeeperAppLauncher: Launched com.whatsapp/.Main explicitly")
                return true
            } catch (e: Exception) {
                Timber.d("BeeperAppLauncher: Failed explicit com.whatsapp launch: ${e.message}")
            }

            // 2. Explicit launcher for WhatsApp Business
            try {
                val explicitW4b = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName("com.whatsapp.w4b", "com.whatsapp.Main")
                    addFlags(ACTIVITY_FLAGS)
                }
                context.startActivity(explicitW4b)
                Timber.d("BeeperAppLauncher: Launched com.whatsapp.w4b/.Main explicitly")
                return true
            } catch (_: Exception) {
            }

            val pm = context.packageManager
            for (pkg in WHATSAPP_PACKAGES) {
                try {
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        launchIntent.addFlags(ACTIVITY_FLAGS)
                        context.startActivity(launchIntent)
                        Timber.d("BeeperAppLauncher: Launched WhatsApp package $pkg")
                        return true
                    }
                } catch (_: Exception) {
                }
            }

            try {
                val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://")).apply {
                    addFlags(ACTIVITY_FLAGS)
                    setPackage("com.whatsapp")
                }
                context.startActivity(waIntent)
                return true
            } catch (e: Exception) {
                Timber.w(e, "BeeperAppLauncher: Failed to launch WhatsApp app")
                return false
            }
        }

        private fun wakeDeviceScreen(context: Context) {
            try {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (powerManager != null && !powerManager.isInteractive) {
                    @Suppress("DEPRECATION")
                    val wakeLock = powerManager.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                        "elementxbeep:call_wake"
                    )
                    wakeLock.acquire(10000L)
                }
            } catch (e: Exception) {
                Timber.w(e, "BeeperAppLauncher: Failed to acquire screen wake lock")
            }
        }

        fun launchInstagram(
            context: Context,
            userOrId: String? = null,
            senderMxid: String? = null,
            roomName: String? = null,
            wakeScreen: Boolean = true,
        ): Boolean {
            if (wakeScreen) {
                wakeDeviceScreen(context)
            }
            return openInstagram(context, userOrId, senderMxid, roomName)
        }

        fun callWhatsAppViaContacts(context: Context, phone: String, video: Boolean = false): Boolean {
            val mimeType = if (video) {
                "vnd.android.cursor.item/vnd.com.whatsapp.video.call"
            } else {
                "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
            }
            return try {
                val projection = arrayOf(
                    ContactsContract.Data._ID,
                    ContactsContract.Data.DATA1,
                    ContactsContract.Data.DATA3,
                )
                context.contentResolver.query(
                    ContactsContract.Data.CONTENT_URI,
                    projection,
                    "${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(mimeType),
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val dataId = cursor.getLong(0)
                        val data1 = cursor.getString(1)
                        val data3 = cursor.getString(2)
                        if (PhoneNormalizer.areSamePhone(phone, data1) || PhoneNormalizer.areSamePhone(phone, data3)) {
                            val dataUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
                            for (pkg in WHATSAPP_PACKAGES) {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(dataUri, mimeType)
                                        setPackage(pkg)
                                        addFlags(ACTIVITY_FLAGS)
                                    }
                                    context.startActivity(intent)
                                    Timber.i("BeeperAppLauncher: Launched direct WhatsApp ${if (video) "video" else "voice"} call via ContactsContract")
                                    return true
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
                false
            } catch (e: Exception) {
                Timber.w(e, "BeeperAppLauncher: Failed direct WhatsApp call via ContactsContract")
                false
            }
        }
    }
}
