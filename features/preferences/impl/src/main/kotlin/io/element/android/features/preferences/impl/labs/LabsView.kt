/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.labs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.libraries.designsystem.atomic.molecules.IconTitleSubtitleMolecule
import io.element.android.libraries.designsystem.atomic.pages.HeaderFooterPage
import io.element.android.libraries.designsystem.components.BigIcon
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.list.SwitchListItem
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.TopAppBar

/**
 * The contents of the Labs screen.
 * Design: https://www.figma.com/design/V0dkfRAW6T3yCQKjahpzkX/ER-46-EX--Threads?node-id=2004-27319&t=yssy1yYYigsGON3s-0
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabsView(
    state: LabsState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isApplyingChanges) {
        ProgressDialog()
    }

    BackHandler(
        enabled = !state.isApplyingChanges,
        onBack = onBack,
    )

    HeaderFooterPage(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
        topBar = {
            TopAppBar(
                titleStr = stringResource(R.string.screen_labs_title),
                navigationIcon = {
                    BackButton(onClick = onBack, enabled = !state.isApplyingChanges)
                }
            )
        },
        header = {
            IconTitleSubtitleMolecule(
                modifier = Modifier.padding(top = 24.dp, start = 24.dp, end = 24.dp),
                title = stringResource(R.string.screen_labs_header_title),
                subTitle = stringResource(R.string.screen_labs_header_description),
                iconStyle = BigIcon.Style.Default(CompoundIcons.Labs())
            )
        },
        contentPadding = PaddingValues(),
        content = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 20.dp),
            ) {
                item {
                    SwitchListItem(
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.MarkAsRead())),
                        headline = "Lectura manual de mensajes",
                        supportingText = "No marca los mensajes como leídos al abrir el chat hasta que presiones \"Marcar como leído\".",
                        value = state.isManualReadReceiptsEnabled,
                        onChange = {
                            state.eventSink(LabsEvent.SetManualReadReceiptsEnabled(it))
                        }
                    )
                }
                if (state.isManualReadReceiptsEnabled) {
                    item {
                        SwitchListItem(
                            modifier = Modifier.padding(start = 24.dp),
                            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.TextFormatting())),
                            headline = "En el separador \"Leer hasta aquí\"",
                            supportingText = "Muestra el botón junto al divisor de mensajes no leídos.",
                            value = state.isShowManualReadBannerEnabled,
                            onChange = {
                                state.eventSink(LabsEvent.SetShowManualReadBanner(it))
                            }
                        )
                    }
                    item {
                        SwitchListItem(
                            modifier = Modifier.padding(start = 24.dp),
                            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.ChevronDown())),
                            headline = "Al fondo del chat",
                            supportingText = "Muestra un botón al final de los mensajes del chat.",
                            value = state.isShowManualReadBottomEnabled,
                            onChange = {
                                state.eventSink(LabsEvent.SetShowManualReadBottom(it))
                            }
                        )
                    }
                    item {
                        SwitchListItem(
                            modifier = Modifier.padding(start = 24.dp),
                            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.MicOn())),
                            headline = "A la izquierda del micrófono",
                            supportingText = "Muestra un botón junto al botón de enviar / nota de voz.",
                            value = state.isShowManualReadInputBarEnabled,
                            onChange = {
                                state.eventSink(LabsEvent.SetShowManualReadInputBar(it))
                            }
                        )
                    }
                }
                item {
                    SwitchListItem(
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.LockOff())),
                        headline = "Ocultar aviso 'No cifrado'",
                        supportingText = "Oculta el indicador de chat no cifrado sobre el cuadro de redacción de mensajes.",
                        value = state.isHideNotEncryptedBadgeEnabled,
                        onChange = {
                            state.eventSink(LabsEvent.SetHideNotEncryptedBadgeEnabled(it))
                        }
                    )
                }
                item {
                    SwitchListItem(
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Document())),
                        headline = stringResource(id = CommonStrings.screen_labs_floating_ai_button_title),
                        supportingText = stringResource(id = CommonStrings.screen_labs_floating_ai_button_description),
                        value = state.isFloatingAiButtonEnabled,
                        onChange = {
                            state.eventSink(LabsEvent.SetFloatingAiButtonEnabled(it))
                        }
                    )
                }
                item {
                    SwitchListItem(
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.MicOn())),
                        headline = stringResource(id = CommonStrings.screen_labs_auto_transcribe_voice_notes_title),
                        supportingText = stringResource(id = CommonStrings.screen_labs_auto_transcribe_voice_notes_description),
                        value = state.isAutoTranscribeVoiceNotesEnabled,
                        onChange = {
                            state.eventSink(LabsEvent.SetAutoTranscribeVoiceNotesEnabled(it))
                        }
                    )
                }
                items(items = state.features, key = { it.key }) { feature ->
                    SwitchListItem(
                        leadingContent = feature.icon?.let { ListItemContent.Icon(it) },
                        headline = feature.title,
                        supportingText = feature.description,
                        value = feature.isEnabled,
                        onChange = {
                            state.eventSink(LabsEvent.ToggleFeature(feature))
                        }
                    )
                }
            }
        }
    )
}

@PreviewsDayNight
@Composable
internal fun LabsViewPreview(@PreviewParameter(LabsStatePreviewParam::class) state: LabsState) {
    ElementPreview {
        LabsView(state = state, onBack = {})
    }
}
