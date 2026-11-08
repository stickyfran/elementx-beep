/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.beeperbridge.api.ContactDossier
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.ui.strings.CommonStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditContactDossierDialog(
    dossier: ContactDossier?,
    targetId: String,
    onDismissRequest: () -> Unit,
    onSave: (ContactDossier) -> Unit,
    modifier: Modifier = Modifier,
) {
    var education by remember(dossier) { mutableStateOf(dossier?.education.orEmpty()) }
    var occupation by remember(dossier) { mutableStateOf(dossier?.occupation.orEmpty()) }
    var location by remember(dossier) { mutableStateOf(dossier?.location.orEmpty()) }
    var birthday by remember(dossier) { mutableStateOf(dossier?.birthday.orEmpty()) }
    var eventsText by remember(dossier) { mutableStateOf(dossier?.keyEvents?.joinToString("\n").orEmpty()) }

    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ElementTheme.colors.bgCanvasDefault,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(CommonStrings.screen_room_details_dossier_action_edit),
                    style = ElementTheme.typography.fontHeadingSmMedium,
                    color = ElementTheme.colors.textPrimary,
                )

                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = education,
                    onValueChange = { education = it },
                    label = { Text(stringResource(CommonStrings.screen_room_details_dossier_education)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = occupation,
                    onValueChange = { occupation = it },
                    label = { Text(stringResource(CommonStrings.screen_room_details_dossier_work)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text(stringResource(CommonStrings.screen_room_details_dossier_location)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = birthday,
                    onValueChange = { birthday = it },
                    label = { Text(stringResource(CommonStrings.screen_room_details_dossier_birthday)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = eventsText,
                    onValueChange = { eventsText = it },
                    label = { Text(stringResource(CommonStrings.screen_room_details_dossier_events)) },
                    placeholder = { Text(stringResource(CommonStrings.screen_room_details_dossier_add_event)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                )

                Spacer(Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        text = stringResource(CommonStrings.screen_room_details_dossier_cancel),
                        onClick = onDismissRequest,
                    )

                    Button(
                        text = stringResource(CommonStrings.screen_room_details_dossier_save),
                        onClick = {
                            val parsedEvents = eventsText.lines()
                                .map { it.trim().removePrefix("•").removePrefix("-").trim() }
                                .filter { it.isNotBlank() }

                            val updated = ContactDossier(
                                id = dossier?.id ?: targetId,
                                education = education.trim().takeIf { it.isNotBlank() },
                                occupation = occupation.trim().takeIf { it.isNotBlank() },
                                location = location.trim().takeIf { it.isNotBlank() },
                                birthday = birthday.trim().takeIf { it.isNotBlank() },
                                keyEvents = parsedEvents,
                            )
                            onSave(updated)
                        }
                    )
                }
            }
        }
    }
}
