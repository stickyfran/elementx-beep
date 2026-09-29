/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperLabel
import io.element.android.features.beeperbridge.api.components.BeeperNetworkBadge
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import io.element.android.libraries.designsystem.theme.components.TextField
import kotlinx.collections.immutable.ImmutableList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageLabelContactsBottomSheet(
    label: BeeperLabel,
    allRooms: ImmutableList<RoomListRoomSummary>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
    onDeleteLabel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    val selectedRoomIds = remember(label.roomIds) {
        mutableStateOf(label.roomIds.toSet())
    }

    val filteredRooms = remember(allRooms, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            allRooms
        } else {
            allRooms.filter {
                it.name?.contains(query, ignoreCase = true) == true ||
                    it.roomId.value.contains(query, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        modifier = modifier,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        onDismissRequest = onDismiss,
        scrollable = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            val titlePrefix = if (label.emoji != null) "${label.emoji} " else ""
            Text(
                text = "Contactos en $titlePrefix${label.title}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            Text(
                text = "Selecciona qué conversaciones pertenecen a esta etiqueta.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Buscar chat o contacto...",
                leadingIcon = {
                    Icon(imageVector = CompoundIcons.Search(), contentDescription = null)
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 350.dp)
            ) {
                if (filteredRooms.isEmpty()) {
                    item {
                        Text(
                            text = "No se encontraron chats.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    items(filteredRooms, key = { it.id }) { room ->
                        val isSelected = selectedRoomIds.value.contains(room.roomId.value)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val current = selectedRoomIds.value.toMutableSet()
                                    if (isSelected) {
                                        current.remove(room.roomId.value)
                                    } else {
                                        current.add(room.roomId.value)
                                    }
                                    selectedRoomIds.value = current
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.size(40.dp)) {
                                Avatar(
                                    avatarData = room.avatarData,
                                    avatarType = AvatarType.Room(),
                                    forcedAvatarSize = 36.dp,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                                val network = room.beeperData?.network ?: room.activeNetwork
                                if (network != null && network != io.element.android.features.beeperbridge.api.BeeperNetwork.UNKNOWN) {
                                    BeeperNetworkBadge(
                                        network = network,
                                        modifier = Modifier.align(Alignment.BottomEnd)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = room.name ?: "",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { checked ->
                                    val current = selectedRoomIds.value.toMutableSet()
                                    if (checked) {
                                        current.add(room.roomId.value)
                                    } else {
                                        current.remove(room.roomId.value)
                                    }
                                    selectedRoomIds.value = current
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        onDeleteLabel()
                        onDismiss()
                    }
                ) {
                    Icon(
                        imageVector = CompoundIcons.Delete(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Eliminar",
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar")
                    }
                    Button(
                        text = "Guardar (${selectedRoomIds.value.size})",
                        onClick = {
                            onSave(selectedRoomIds.value.toList())
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
