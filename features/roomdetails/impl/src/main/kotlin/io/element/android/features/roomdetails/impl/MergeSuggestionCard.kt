/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.beeperbridge.api.MergeSuggestion
import io.element.android.features.beeperbridge.api.MergeSuggestionReason
import io.element.android.features.beeperbridge.api.components.BeeperNetworkBadge
import io.element.android.libraries.ui.strings.R as StringR

@Composable
fun MergeSuggestionCard(
    suggestion: MergeSuggestion,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            suggestion.candidateNetwork?.let { network ->
                BeeperNetworkBadge(network = network)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = "Sugerencia de unificación",
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val description = when (suggestion.reason) {
            MergeSuggestionReason.SAME_PHONE_AS_CONTACT -> {
                val contact = suggestion.matchedContactName ?: suggestion.candidateDisplayName
                "Este chat parece pertenecer a $contact (mismo número en tu libreta)."
            }
            MergeSuggestionReason.SAME_NAME_AS_CONTACT -> {
                val contact = suggestion.matchedContactName ?: suggestion.candidateDisplayName
                "Coincide con el contacto $contact en tu libreta."
            }
        }

        Text(
            text = description,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(
                    text = "No es la misma",
                    style = ElementTheme.typography.fontBodySmMedium,
                    color = ElementTheme.colors.textSecondary,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElementTheme.colors.bgActionPrimaryRest,
                    contentColor = ElementTheme.colors.textOnSolidPrimary,
                ),
            ) {
                Text(
                    text = "Unificar",
                    style = ElementTheme.typography.fontBodySmMedium,
                )
            }
        }
    }
}
