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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperLabel
import io.element.android.features.beeperbridge.api.components.BeeperNetworkBadge
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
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
    var searchQuery by remember(label.id) { mutableStateOf("") }
    var selectedRoomIds by remember(label.id) {
        mutableStateOf(label.roomIds.toSet())
    }

    val filteredRooms = remember(allRooms, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            allRooms
        } else {
            allRooms.filter { room ->
                room.name?.contains(query, ignoreCase = true) == true ||
                    room.roomId.value.contains(query, ignoreCase = true) ||
                    room.beeperData?.network?.displayName?.contains(query, ignoreCase = true) == true ||
                    room.mergedNetworks.any { it.displayName.contains(query, ignoreCase = true) }
            }
        }
    }

    ModalBottomSheet(
        modifier = modifier,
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
                style = ElementTheme.typography.fontHeadingSmMedium,
                color = ElementTheme.colors.textPrimary,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            Text(
                text = "Selecciona qué conversaciones pertenecen a esta etiqueta",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Buscar chat o contacto",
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
                            text = if (allRooms.isEmpty()) "Cargando chats" else "No se encontraron chats",
                            style = ElementTheme.typography.fontBodySmRegular,
                            color = ElementTheme.colors.textSecondary,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    items(filteredRooms, key = { it.id }) { room ->
                        val groupRoomIds = remember(room.id, room.siblingRoomIds) {
                            listOf(room.roomId.value) + room.siblingRoomIds
                        }
                        val isSelected = groupRoomIds.any { it in selectedRoomIds }
                        fun toggleSelection(select: Boolean) {
                            val current = selectedRoomIds.toMutableSet()
                            if (select) {
                                current.addAll(groupRoomIds)
                            } else {
                                current.removeAll(groupRoomIds.toSet())
                            }
                            selectedRoomIds = current
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { toggleSelection(!isSelected) }
                                .padding(vertical = 8.dp),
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
                                style = if (isSelected) ElementTheme.typography.fontBodyLgMedium else ElementTheme.typography.fontBodyLgRegular,
                                color = ElementTheme.colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { checked -> toggleSelection(checked) }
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
                    text = "Eliminar",
                    destructive = true,
                    onClick = {
                        onDeleteLabel()
                        onDismiss()
                    }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = "Cancelar",
                        onClick = onDismiss,
                    )
                    Button(
                        text = "Guardar (${selectedRoomIds.size})",
                        onClick = {
                            onSave(selectedRoomIds.toList())
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
