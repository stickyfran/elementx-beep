/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.ContactDossier
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

data class DossierFastActions(
    val whatsAppPhone: String? = null,
    val whatsAppPhones: List<String> = whatsAppPhone?.let(::listOf).orEmpty(),
    val instagramHandle: String? = null,
    val instagramHandles: List<String> = instagramHandle?.let(::listOf).orEmpty(),
    val dialablePhone: String? = null,
    val dialablePhones: List<String> = dialablePhone?.let(::listOf).orEmpty(),
    val systemContactId: Long? = null,
    val postalAddress: String? = null,
    val email: String? = null,
    val birthday: String? = null,
) {
    val hasWhatsApp: Boolean
        get() = whatsAppPhones.isNotEmpty() || !whatsAppPhone.isNullOrBlank()

    val hasDialablePhone: Boolean
        get() = dialablePhones.isNotEmpty() || !dialablePhone.isNullOrBlank()

    val hasAnyAction: Boolean
        get() = hasWhatsApp ||
            !whatsAppPhone.isNullOrBlank() ||
            instagramHandles.isNotEmpty() ||
            !instagramHandle.isNullOrBlank() ||
            dialablePhones.isNotEmpty() ||
            !dialablePhone.isNullOrBlank() ||
            (systemContactId != null && systemContactId > 0) ||
            !postalAddress.isNullOrBlank()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactDossierCard(
    dossier: ContactDossier?,
    fastActions: DossierFastActions?,
    isRefreshing: Boolean,
    onEditClick: () -> Unit,
    onAiRefreshClick: () -> Unit,
    onWhatsAppClick: (String) -> Unit,
    onInstagramClick: (String) -> Unit,
    onCallClick: (String) -> Unit,
    onSystemContactClick: (Long) -> Unit,
    onPostalAddressClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = ElementTheme.colors.bgSubtleSecondary,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header Row: Title + Action buttons (Edit & AI Refresh)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = CompoundIcons.UserProfile(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconAccentPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(CommonStrings.screen_room_details_dossier_title),
                        style = ElementTheme.typography.fontBodyLgMedium,
                        color = ElementTheme.colors.textPrimary,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(20.dp)
                                .padding(2.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onAiRefreshClick)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CompoundIcons.Document(),
                                contentDescription = stringResource(CommonStrings.screen_room_details_dossier_action_ai_refresh),
                                tint = ElementTheme.colors.iconPrimary,
                            )
                        }
                    }

                    Spacer(Modifier.width(4.dp))

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onEditClick)
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CompoundIcons.Edit(),
                            contentDescription = stringResource(CommonStrings.screen_room_details_dossier_action_edit),
                            tint = ElementTheme.colors.iconPrimary,
                        )
                    }
                }
            }

            // Fast Actions Bar
            if (fastActions != null && fastActions.hasAnyAction) {
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val allWaPhones = (fastActions.whatsAppPhones + listOfNotNull(fastActions.whatsAppPhone))
                        .filter { it.isNotBlank() }
                        .distinct()
                    allWaPhones.forEach { phone ->
                        val displayPhone = PhoneNormalizer.formatForDisplay(phone) ?: phone
                        FastActionChip(
                            label = displayPhone,
                            icon = CompoundIcons.Chat(),
                            badgeColor = Color(0xFF25D366),
                            onClick = { onWhatsAppClick(phone) },
                        )
                    }

                    val allIgHandles = (fastActions.instagramHandles + listOfNotNull(fastActions.instagramHandle))
                        .filter { it.isNotBlank() }
                        .distinct()
                    allIgHandles.forEach { handle ->
                        val displayHandle = if (handle.startsWith("@")) handle else "@$handle"
                        FastActionChip(
                            label = displayHandle,
                            icon = CompoundIcons.UserProfile(),
                            badgeColor = Color(0xFFE1306C),
                            onClick = { onInstagramClick(handle) },
                        )
                    }

                    val allCallPhones = (fastActions.dialablePhones + listOfNotNull(fastActions.dialablePhone))
                        .filter { it.isNotBlank() }
                        .distinct()
                    allCallPhones.forEach { phone ->
                        val displayPhone = PhoneNormalizer.formatForDisplay(phone) ?: phone
                        val label = if (allCallPhones.size > 1) {
                            "${stringResource(CommonStrings.screen_room_details_dossier_action_call)} $displayPhone"
                        } else {
                            stringResource(CommonStrings.screen_room_details_dossier_action_call)
                        }
                        FastActionChip(
                            label = label,
                            icon = CompoundIcons.VoiceCall(),
                            badgeColor = ElementTheme.colors.iconAccentPrimary,
                            onClick = { onCallClick(phone) },
                        )
                    }

                    fastActions.systemContactId?.let { cId ->
                        FastActionChip(
                            label = stringResource(CommonStrings.screen_room_details_dossier_action_contacts),
                            icon = CompoundIcons.User(),
                            badgeColor = ElementTheme.colors.iconSecondary,
                            onClick = { onSystemContactClick(cId) },
                        )
                    }

                    fastActions.postalAddress?.let { address ->
                        FastActionChip(
                            label = stringResource(CommonStrings.screen_room_details_dossier_action_open_map),
                            icon = CompoundIcons.LocationPin(),
                            badgeColor = Color(0xFFFF9800),
                            onClick = { onPostalAddressClick?.invoke(address) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Dossier Facts Sections (enriched with WebDAV/Android contact metadata)
            val allCallPhones = (fastActions?.dialablePhones.orEmpty() + listOfNotNull(fastActions?.dialablePhone))
                .filter { it.isNotBlank() }
                .distinct()
            val multiplePhonesText = if (allCallPhones.size > 1) {
                allCallPhones.joinToString(", ") { PhoneNormalizer.formatForDisplay(it) ?: it }
            } else null
            val effectiveLocation = dossier?.location?.takeIf { it.isNotBlank() } ?: fastActions?.postalAddress?.takeIf { it.isNotBlank() }
            val effectiveBirthday = dossier?.birthday?.takeIf { it.isNotBlank() } ?: fastActions?.birthday?.takeIf { it.isNotBlank() }
            val effectiveEmail = fastActions?.email?.takeIf { it.isNotBlank() }
            val hasFacts = (dossier != null && !dossier.isEmpty) || effectiveLocation != null || effectiveBirthday != null || effectiveEmail != null || multiplePhonesText != null

            if (!hasFacts) {
                Text(
                    text = stringResource(CommonStrings.screen_room_details_dossier_empty),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    multiplePhonesText?.let { phones ->
                        DossierFactRow(
                            icon = CompoundIcons.VoiceCall(),
                            label = stringResource(CommonStrings.screen_room_details_dossier_phones),
                            value = phones,
                        )
                    }

                    dossier?.education?.takeIf { it.isNotBlank() }?.let { edu ->
                        DossierFactRow(
                            icon = CompoundIcons.UserProfile(),
                            label = stringResource(CommonStrings.screen_room_details_dossier_education),
                            value = edu,
                        )
                    }

                    dossier?.occupation?.takeIf { it.isNotBlank() }?.let { work ->
                        DossierFactRow(
                            icon = CompoundIcons.Company(),
                            label = stringResource(CommonStrings.screen_room_details_dossier_work),
                            value = work,
                        )
                    }

                    effectiveLocation?.let { loc ->
                        DossierFactRow(
                            icon = CompoundIcons.LocationPin(),
                            label = stringResource(CommonStrings.screen_room_details_dossier_location),
                            value = loc,
                            onClick = onPostalAddressClick?.let { action -> { action(loc) } },
                        )
                    }

                    effectiveBirthday?.let { bday ->
                        DossierFactRow(
                            icon = CompoundIcons.Calendar(),
                            label = stringResource(CommonStrings.screen_room_details_dossier_birthday),
                            value = bday,
                        )
                    }

                    effectiveEmail?.let { mail ->
                        DossierFactRow(
                            icon = CompoundIcons.Email(),
                            label = stringResource(CommonStrings.screen_room_details_dossier_email),
                            value = mail,
                        )
                    }

                    if (dossier?.keyEvents?.isNotEmpty() == true) {
                        DossierEventsRow(
                            events = dossier.keyEvents,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FastActionChip(
    label: String,
    icon: ImageVector,
    badgeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = ElementTheme.colors.bgCanvasDefault,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElementTheme.colors.iconPrimary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textPrimary,
            )
        }
    }
}

@Composable
private fun DossierFactRow(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val rowModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = label,
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textSecondary,
            )
            Text(
                text = value,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textPrimary,
            )
        }
    }
}

@Composable
private fun DossierEventsRow(
    events: List<String>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = CompoundIcons.Info(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = stringResource(CommonStrings.screen_room_details_dossier_events),
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textSecondary,
            )
            Spacer(Modifier.height(4.dp))
            events.forEach { event ->
                Text(
                    text = "• $event",
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textPrimary,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}
