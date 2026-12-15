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
    fun isWhatsAppCallMessage(body: CharSequence?): Boolean = isWhatsAppCall(body)

    fun isInstagramCallMessage(body: CharSequence?, senderMxid: String? = null, roomName: String? = null): Boolean {
        val isIgRoom = (senderMxid?.contains("instagram", ignoreCase = true) == true) ||
            (roomName?.contains("Instagram", ignoreCase = true) == true)
        return isInstagramCall(body, isIgRoom)
    }

    fun shouldTriggerCallLaunch(body: CharSequence?, originServerTs: Long, senderMxid: String? = null, roomName: String? = null): Boolean {
        if (!isWhatsAppCall(body) && !isInstagramCallMessage(body, senderMxid, roomName)) return false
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
        if (shouldTriggerCallLaunch(body, originServerTs, senderMxid, roomName)) {
            if (isInstagramCallMessage(body, senderMxid, roomName)) {
                Timber.i("BeeperCallInterceptor: Intercepted incoming Instagram call event! Launching Piko Instagram...")
                return beeperAppLauncher.launchInstagramApp(wakeScreen = true)
            }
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

        fun isInstagramCall(body: CharSequence?, isInstagramContext: Boolean = true): Boolean {
            if (!isInstagramContext || body == null) return false
            val text = body.toString()
            return text.contains("started a video chat", ignoreCase = true) ||
                text.contains("started an audio call", ignoreCase = true) ||
                text.contains("calling you on Instagram", ignoreCase = true) ||
                text.contains("inició un chat de video", ignoreCase = true) ||
                text.contains("inició una videollamada", ignoreCase = true) ||
                text.contains("inició una llamada", ignoreCase = true) ||
                (text.contains("Llamada entrante", ignoreCase = true) && text.contains("Instagram", ignoreCase = true))
        }
    }
}
