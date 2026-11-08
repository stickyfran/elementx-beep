/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.test

import io.element.android.features.voicetranscription.api.VoiceTranscriptionService
import io.element.android.features.voicetranscription.api.VoiceTranscriptionServiceFactory
import io.element.android.libraries.matrix.api.core.SessionId

class FakeVoiceTranscriptionServiceFactory(
    val service: VoiceTranscriptionService = FakeVoiceTranscriptionService(),
) : VoiceTranscriptionServiceFactory {
    override fun get(sessionId: SessionId): VoiceTranscriptionService = service
}
