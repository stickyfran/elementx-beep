/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import org.junit.Test

class PhoneNormalizerTest {

    @Test
    fun `extractDigits handles null, formatted, and special characters`() {
        assertThat(PhoneNormalizer.extractDigits(null)).isEmpty()
        assertThat(PhoneNormalizer.extractDigits("+54 9 11 1234-5678")).isEqualTo("5491112345678")
        assertThat(PhoneNormalizer.extractDigits("(011) 15-4444-5555")).isEqualTo("0111544445555")
    }

    @Test
    fun `normalize strips 00 prefix and argentinian 9 mobile prefix`() {
        assertThat(PhoneNormalizer.normalize("005491112345678")).isEqualTo("541112345678")
        assertThat(PhoneNormalizer.normalize("+54 9 11 1234 5678")).isEqualTo("541112345678")
        assertThat(PhoneNormalizer.normalize("+54 11 1234 5678")).isEqualTo("541112345678")
        assertThat(PhoneNormalizer.normalize("+1 (555) 234-5678")).isEqualTo("15552345678")
    }

    @Test
    fun `areSamePhone matches identical and mobile formatted Argentine numbers`() {
        assertThat(
            PhoneNormalizer.areSamePhone("+54 9 11 1234 5678", "541112345678")
        ).isTrue()
        assertThat(
            PhoneNormalizer.areSamePhone("5491112345678", "+54 9 11 1234-5678")
        ).isTrue()
        assertThat(
            PhoneNormalizer.areSamePhone("1112345678", "+54 9 11 1234 5678")
        ).isTrue()
    }

    @Test
    fun `areSamePhone rejects different numbers and empty strings`() {
        assertThat(PhoneNormalizer.areSamePhone(null, "12345678")).isFalse()
        assertThat(PhoneNormalizer.areSamePhone("", "")).isFalse()
        assertThat(PhoneNormalizer.areSamePhone("541112345678", "541198765432")).isFalse()
    }

    @Test
    fun `formatForDisplay formats Argentine and international numbers elegantly`() {
        assertThat(PhoneNormalizer.formatForDisplay(null)).isNull()
        assertThat(PhoneNormalizer.formatForDisplay("")).isNull()
        assertThat(PhoneNormalizer.formatForDisplay("5491122466999")).isEqualTo("+54 9 11 2246-6999")
        assertThat(PhoneNormalizer.formatForDisplay("+5491122466999")).isEqualTo("+54 9 11 2246-6999")
        assertThat(PhoneNormalizer.formatForDisplay("541122466999")).isEqualTo("+54 11 2246-6999")
        assertThat(PhoneNormalizer.formatForDisplay("15551234567")).isEqualTo("+15551234567")
    }
}
