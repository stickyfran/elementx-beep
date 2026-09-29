/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.AiSummaryScope
import io.element.android.features.beeperbridge.api.AiSummaryState
import io.element.android.features.beeperbridge.test.FakeBeeperAiSummaryService
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultBeeperAiSummaryServiceTest {

    @Test
    fun `initial state is Idle`() = runTest {
        val service = FakeBeeperAiSummaryService()
        val flow = service.getSummaryStateFlow("!test:server")
        assertThat(flow.value).isEqualTo(AiSummaryState.Idle)
    }

    @Test
    fun `generateSummary updates state to Success on success`() = runTest {
        val service = FakeBeeperAiSummaryService()
        service.resultToReturn = Result.success("Resumen generado")

        val result = service.generateSummary(
            roomId = "!test:server",
            roomName = "Mi Grupo",
            scope = AiSummaryScope.WEEK,
        )

        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isEqualTo("Resumen generado")

        val state = service.getSummaryStateFlow("!test:server").value
        assertThat(state).isInstanceOf(AiSummaryState.Success::class.java)
        val success = state as AiSummaryState.Success
        assertThat(success.summary).isEqualTo("Resumen generado")
        assertThat(success.scope).isEqualTo(AiSummaryScope.WEEK)
    }

    @Test
    fun `generateSummary updates state to Error on failure`() = runTest {
        val service = FakeBeeperAiSummaryService()
        service.resultToReturn = Result.failure(Exception("Error de red"))

        val result = service.generateSummary(
            roomId = "!test:server",
            roomName = "Mi Grupo",
            scope = AiSummaryScope.UNREAD,
        )

        assertThat(result.isFailure).isTrue()

        val state = service.getSummaryStateFlow("!test:server").value
        assertThat(state).isInstanceOf(AiSummaryState.Error::class.java)
        val error = state as AiSummaryState.Error
        assertThat(error.message).isEqualTo("Error de red")
    }

    @Test
    fun `dismissSummary sets isDismissedFromTimeline to true`() = runTest {
        val service = FakeBeeperAiSummaryService()
        service.emitState("!test:server", AiSummaryState.Success("Resumen", AiSummaryScope.ALL, "gemini"))

        service.dismissSummary("!test:server")

        val state = service.getSummaryStateFlow("!test:server").value
        assertThat(state).isInstanceOf(AiSummaryState.Success::class.java)
        assertThat((state as AiSummaryState.Success).isDismissedFromTimeline).isTrue()
    }

    @Test
    fun `clearHistory resets state to Idle`() = runTest {
        val service = FakeBeeperAiSummaryService()
        service.emitState("!test:server", AiSummaryState.Success("Resumen", AiSummaryScope.ALL, "gemini"))

        service.clearHistory("!test:server")

        assertThat(service.getSummaryStateFlow("!test:server").value).isEqualTo(AiSummaryState.Idle)
    }
}
