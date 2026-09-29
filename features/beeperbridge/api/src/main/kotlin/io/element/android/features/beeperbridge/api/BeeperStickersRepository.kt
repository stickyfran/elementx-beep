/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

interface BeeperStickersRepository {
    fun getStickersFlow(): Flow<List<BeeperSticker>>
    suspend fun getStickers(): List<BeeperSticker>
    suspend fun addSticker(
        url: String,
        body: String,
        width: Int? = null,
        height: Int? = null,
        mimeType: String? = null,
    ): Result<Boolean>
    suspend fun syncFromRemote(): Result<Unit>
}

class FakeBeeperStickersRepository(
    initialStickers: List<BeeperSticker> = emptyList(),
) : BeeperStickersRepository {
    private val stickersFlow = MutableStateFlow(initialStickers)
    override fun getStickersFlow(): Flow<List<BeeperSticker>> = stickersFlow
    override suspend fun getStickers(): List<BeeperSticker> = stickersFlow.value
    override suspend fun addSticker(
        url: String,
        body: String,
        width: Int?,
        height: Int?,
        mimeType: String?,
    ): Result<Boolean> {
        val current = stickersFlow.value.toMutableList()
        if (current.any { it.url == url }) return Result.success(false)
        current.add(BeeperSticker("sticker_${System.currentTimeMillis()}", url, body, width, height, mimeType))
        stickersFlow.value = current
        return Result.success(true)
    }
    override suspend fun syncFromRemote(): Result<Unit> = Result.success(Unit)
}
