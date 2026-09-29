/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import timber.log.Timber
import kotlin.math.abs

@SingleIn(AppScope::class)
class BeeperCallInterceptor @Inject constructor(
    private val beeperAppLauncher: BeeperAppLauncher,
) {
    fun isWhatsAppCallMessage(body: CharSequence?): Boolean {
        if (body == null) return false
        val text = body.toString()
        return text.contains("Incoming call. Use the WhatsApp app to answer", ignoreCase = true) ||
            text.contains("Use the WhatsApp app to answer", ignoreCase = true) ||
            (text.contains("Llamada entrante", ignoreCase = true) && text.contains("WhatsApp", ignoreCase = true))
    }

    fun shouldTriggerCallLaunch(body: CharSequence?, originServerTs: Long): Boolean {
        if (!isWhatsAppCallMessage(body)) return false
        val now = System.currentTimeMillis()
        val diff = abs(now - originServerTs)
        return diff < MAX_CALL_EVENT_AGE_MS
    }

    fun interceptCall(
        body: CharSequence?,
        originServerTs: Long,
        senderMxid: String? = null,
        roomName: String? = null,
    ): Boolean {
        if (shouldTriggerCallLaunch(body, originServerTs)) {
            Timber.i("BeeperCallInterceptor: Intercepted incoming WhatsApp call event! Launching WhatsApp app...")
            return if (senderMxid != null || roomName != null) {
                beeperAppLauncher.openWhatsApp(senderMxid = senderMxid, roomName = roomName, wakeScreen = true)
            } else {
                beeperAppLauncher.launchWhatsAppApp(wakeScreen = true)
            }
        }
        return false
    }

    companion object {
        const val MAX_CALL_EVENT_AGE_MS = 45_000L // 45 seconds tolerance (matches FluffyBeep)

        fun isWhatsAppCall(body: CharSequence?): Boolean {
            if (body == null) return false
            val text = body.toString()
            return text.contains("Incoming call. Use the WhatsApp app to answer", ignoreCase = true) ||
                text.contains("Use the WhatsApp app to answer", ignoreCase = true) ||
                (text.contains("Llamada entrante", ignoreCase = true) && text.contains("WhatsApp", ignoreCase = true))
        }
    }
}
