/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.BeeperInstagramReelResolver
import io.element.android.features.beeperbridge.api.InstagramReelMedia

class FakeBeeperInstagramReelResolver(
    private val result: Result<InstagramReelMedia> = Result.failure(Exception("Fake reel resolver")),
) : BeeperInstagramReelResolver {
    override suspend fun resolveReel(url: String): Result<InstagramReelMedia> = result
}
