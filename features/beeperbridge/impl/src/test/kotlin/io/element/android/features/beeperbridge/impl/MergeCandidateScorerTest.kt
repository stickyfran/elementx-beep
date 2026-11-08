/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.MergeSuggestionReason
import org.junit.Test

class MergeCandidateScorerTest {

    private val scorer = MergeCandidateScorer()

    @Test
    fun `score - returns SAME_PHONE_AS_CONTACT when both match contact phone`() {
        val roomWa1 = MergeCandidateScorer.CandidateRoom(
            roomId = "!r1:server",
            displayName = "Juan",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_5491112345678:server",
        )
        val roomWa2 = MergeCandidateScorer.CandidateRoom(
            roomId = "!r2:server",
            displayName = "Juan WA",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_541112345678:server",
        )
        val contact = AndroidContactInfo(
            contactId = 1L,
            displayName = "Juan Pérez",
            phoneNumber = "+54 9 11 1234-5678",
        )

        val suggestion = scorer.score(roomWa1, roomWa2, listOf(contact))
        assertThat(suggestion).isNotNull()
        assertThat(suggestion?.reason).isEqualTo(MergeSuggestionReason.SAME_PHONE_AS_CONTACT)
        assertThat(suggestion?.confidence).isAtLeast(0.9f)
    }

    @Test
    fun `score - matches WhatsApp and Instagram when names match contact in address book`() {
        val roomWa = MergeCandidateScorer.CandidateRoom(
            roomId = "!wa:server",
            displayName = "Agustina (WhatsApp)",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_5491144445555:server",
        )
        val roomIg = MergeCandidateScorer.CandidateRoom(
            roomId = "!ig:server",
            displayName = "Agustina (Instagram)",
            network = BeeperNetwork.INSTAGRAM,
            realContactMxid = null,
        )
        val contact = AndroidContactInfo(
            contactId = 2L,
            displayName = "Agustina",
            phoneNumber = "011 4444-5555",
        )

        val suggestion = scorer.score(roomWa, roomIg, listOf(contact))
        assertThat(suggestion).isNotNull()
        assertThat(suggestion?.reason).isEqualTo(MergeSuggestionReason.SAME_NAME_AS_CONTACT)
        assertThat(suggestion?.candidateRoomId).isEqualTo("!ig:server")
    }

    @Test
    fun `score - rejects same room or no matching signals`() {
        val room1 = MergeCandidateScorer.CandidateRoom(
            roomId = "!r1:server",
            displayName = "Lucas",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_1111:server",
        )
        val room2 = MergeCandidateScorer.CandidateRoom(
            roomId = "!r2:server",
            displayName = "Martín",
            network = BeeperNetwork.INSTAGRAM,
            realContactMxid = null,
        )

        val sameRoom = scorer.score(room1, room1, emptyList())
        assertThat(sameRoom).isNull()

        val unrelated = scorer.score(room1, room2, emptyList())
        assertThat(unrelated).isNull()
    }

    @Test
    fun `score - matches multiple phone numbers belonging to same contact (Bruno Musco case)`() {
        val roomWa1 = MergeCandidateScorer.CandidateRoom(
            roomId = "!r1:server",
            displayName = "Bruno Musco",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_5491111112222:server",
        )
        val roomWa2 = MergeCandidateScorer.CandidateRoom(
            roomId = "!r2:server",
            displayName = "Bruno Trabajo",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_5491188889999:server",
        )
        val contact = AndroidContactInfo(
            contactId = 42L,
            displayName = "Bruno Musco",
            phoneNumbers = listOf("+54 9 11 1111-2222", "+54 9 11 8888-9999"),
        )

        val suggestion = scorer.score(roomWa1, roomWa2, listOf(contact))
        assertThat(suggestion).isNotNull()
        assertThat(suggestion?.reason).isEqualTo(MergeSuggestionReason.SAME_PHONE_AS_CONTACT)
        assertThat(suggestion?.confidence).isAtLeast(0.9f)
        assertThat(suggestion?.matchedContactName).isEqualTo("Bruno Musco")
    }

    @Test
    fun `score - matches Instagram handle with dots or underscores to contact name`() {
        val roomWa = MergeCandidateScorer.CandidateRoom(
            roomId = "!wa:server",
            displayName = "Bruno Musco",
            network = BeeperNetwork.WHATSAPP,
            realContactMxid = "@whatsapp_5491111112222:server",
        )
        val roomIg = MergeCandidateScorer.CandidateRoom(
            roomId = "!ig:server",
            displayName = "bruno.musco",
            network = BeeperNetwork.INSTAGRAM,
            realContactMxid = "@instagram_bruno.musco:server",
        )
        val contact = AndroidContactInfo(
            contactId = 42L,
            displayName = "Bruno Musco",
            phoneNumbers = listOf("+54 9 11 1111-2222"),
        )

        val suggestion = scorer.score(roomWa, roomIg, listOf(contact))
        assertThat(suggestion).isNotNull()
        assertThat(suggestion?.reason).isEqualTo(MergeSuggestionReason.SAME_NAME_AS_CONTACT)
        assertThat(suggestion?.matchedContactName).isEqualTo("Bruno Musco")
    }
}
