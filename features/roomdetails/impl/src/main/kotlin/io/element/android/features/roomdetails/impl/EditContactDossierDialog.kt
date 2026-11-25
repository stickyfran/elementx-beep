/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.ContactDossier
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.ui.strings.CommonStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditContactDossierDialog(
    dossier: ContactDossier?,
    targetId: String,
    currentDisplayName: String,
    currentPhone: String?,
    currentInstagram: String?,
    mergedSiblingRooms: List<Pair<String, String>>,
    onDismissRequest: () -> Unit,
    onSave: (
        dossier: ContactDossier,
        newDisplayName: String,
        newPhone: String?,
        newInstagramHandle: String?,
        removedSiblingRoomIds: List<String>,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    var displayName by remember(currentDisplayName) { mutableStateOf(currentDisplayName) }
    var phone by remember(currentPhone) { mutableStateOf(currentPhone.orEmpty()) }
    var instagram by remember(currentInstagram) { mutableStateOf(currentInstagram.orEmpty()) }

    var education by remember(dossier) { mutableStateOf(dossier?.education.orEmpty()) }
    var occupation by remember(dossier) { mutableStateOf(dossier?.occupation.orEmpty()) }
    var location by remember(dossier) { mutableStateOf(dossier?.location.orEmpty()) }
    var birthday by remember(dossier) { mutableStateOf(dossier?.birthday.orEmpty()) }
    var eventsText by remember(dossier) { mutableStateOf(dossier?.keyEvents?.joinToString("\n").orEmpty()) }

    val removedRooms = remember { mutableStateListOf<String>() }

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
                    text = "Editar contacto unificado",
                    style = ElementTheme.typography.fontHeadingSmMedium,
                    color = ElementTheme.colors.textPrimary,
                )

                Text(
                    text = "Los cambios se sincronizan con la libreta de Android, Beeper y Matrix.",
                    style = ElementTheme.typography.fontBodyXsRegular,
                    color = ElementTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Nombre del contacto") },
                    leadingIcon = {
                        Icon(CompoundIcons.User(), contentDescription = null, tint = ElementTheme.colors.iconSecondary)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Teléfono / WhatsApp") },
                    leadingIcon = {
                        Icon(CompoundIcons.VoiceCall(), contentDescription = null, tint = ElementTheme.colors.iconSecondary)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = instagram,
                    onValueChange = { instagram = it },
                    label = { Text("Usuario de Instagram (@)") },
                    leadingIcon = {
                        Icon(CompoundIcons.Share(), contentDescription = null, tint = ElementTheme.colors.iconSecondary)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                if (mergedSiblingRooms.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Salas fusionadas en este contacto",
                        style = ElementTheme.typography.fontBodySmMedium,
                        color = ElementTheme.colors.textPrimary,
                    )

                    mergedSiblingRooms.forEach { (roomId, roomLabel) ->
                        val isRemoved = removedRooms.contains(roomId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = roomLabel,
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = if (isRemoved) ElementTheme.colors.textDisabled else ElementTheme.colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (isRemoved) {
                                TextButton(
                                    text = "Restaurar",
                                    onClick = { removedRooms.remove(roomId) },
                                )
                            } else {
                                TextButton(
                                    text = "Desvincular",
                                    onClick = { removedRooms.add(roomId) },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Detalles y Dossier",
                    style = ElementTheme.typography.fontBodySmMedium,
                    color = ElementTheme.colors.textPrimary,
                )

                Spacer(Modifier.height(8.dp))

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
                    minLines = 2,
                    maxLines = 5,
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
                            onSave(
                                updated,
                                displayName.trim(),
                                phone.trim().takeIf { it.isNotBlank() },
                                instagram.trim().removePrefix("@").takeIf { it.isNotBlank() },
                                removedRooms.toList(),
                            )
                        }
                    )
                }
            }
        }
    }
}
