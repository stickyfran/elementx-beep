/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.api

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

@Composable
fun VoiceTranscriptionView(
    state: VoiceTranscriptionState,
    onTranscribeClick: () -> Unit,
    onToggleExpanded: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(top = 4.dp),
    ) {
        when (state) {
            is VoiceTranscriptionState.Idle -> {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onTranscribeClick)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = CompoundIcons.Chat(),
                        contentDescription = stringResource(CommonStrings.screen_room_voice_transcription_action),
                        modifier = Modifier.size(14.dp),
                        tint = ElementTheme.colors.iconSecondary,
                    )
                    Text(
                        text = stringResource(CommonStrings.screen_room_voice_transcription_action),
                        style = ElementTheme.typography.fontBodyXsRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
            }
            is VoiceTranscriptionState.Loading -> {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = ElementTheme.colors.iconPrimary,
                    )
                    Text(
                        text = stringResource(CommonStrings.screen_room_voice_transcription_loading),
                        style = ElementTheme.typography.fontBodyXsRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
            }
            is VoiceTranscriptionState.Success -> {
                val shape = RoundedCornerShape(8.dp)
                val hasSummary = !state.summary.isNullOrEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(min = 260.dp)
                        .clip(shape)
                        .background(ElementTheme.colors.bgSubtlePrimary)
                        .border(0.5.dp, ElementTheme.colors.borderInteractiveSecondary, shape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleExpanded),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (hasSummary) "✨ " + stringResource(CommonStrings.screen_room_voice_transcription_summary_title)
                            else "🎙️ " + stringResource(CommonStrings.screen_room_voice_transcription_title),
                            style = ElementTheme.typography.fontBodyXsMedium,
                            color = ElementTheme.colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onTranscribeClick,
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector = CompoundIcons.Restart(),
                                contentDescription = stringResource(CommonStrings.screen_room_voice_transcription_retry),
                                modifier = Modifier.size(14.dp),
                                tint = ElementTheme.colors.iconSecondary,
                            )
                        }
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Transcription", state.text)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(
                                    context,
                                    context.getString(CommonStrings.screen_room_voice_transcription_copied),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector = CompoundIcons.Copy(),
                                contentDescription = stringResource(CommonStrings.screen_room_voice_transcription_copy),
                                modifier = Modifier.size(14.dp),
                                tint = ElementTheme.colors.iconSecondary,
                            )
                        }
                        Icon(
                            imageVector = if (state.isExpanded) CompoundIcons.ChevronUp() else CompoundIcons.ChevronDown(),
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = ElementTheme.colors.iconTertiary,
                        )
                    }

                    if (hasSummary) {
                        Spacer(modifier = Modifier.height(4.dp))
                        state.summary?.forEach { bullet ->
                            Row(
                                modifier = Modifier.padding(vertical = 1.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "•",
                                    style = ElementTheme.typography.fontBodySmMedium,
                                    color = ElementTheme.colors.textPrimary,
                                )
                                Text(
                                    text = bullet,
                                    style = ElementTheme.typography.fontBodySmRegular.copy(lineHeight = 18.sp),
                                    color = ElementTheme.colors.textPrimary,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (state.isExpanded) stringResource(CommonStrings.screen_room_voice_transcription_hide_full)
                            else stringResource(CommonStrings.screen_room_voice_transcription_show_full),
                            style = ElementTheme.typography.fontBodyXsMedium,
                            color = ElementTheme.colors.textActionAccent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onToggleExpanded)
                                .padding(vertical = 2.dp),
                        )
                    }

                    if (state.isExpanded) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.text,
                            style = ElementTheme.typography.fontBodySmRegular.copy(lineHeight = 18.sp),
                            color = if (hasSummary) ElementTheme.colors.textSecondary else ElementTheme.colors.textPrimary,
                        )
                    }
                }
            }
            is VoiceTranscriptionState.Error -> {
                val shape = RoundedCornerShape(8.dp)
                val errorText = when (state.error) {
                    TranscriptionError.OFFLINE -> stringResource(CommonStrings.screen_room_voice_transcription_error_offline)
                    TranscriptionError.SERVER_UNREACHABLE -> stringResource(CommonStrings.screen_room_voice_transcription_error_server)
                    TranscriptionError.AUDIO_UNAVAILABLE -> stringResource(CommonStrings.screen_room_voice_transcription_error_audio)
                    TranscriptionError.RATE_LIMITED -> stringResource(CommonStrings.screen_room_voice_transcription_error_rate_limited)
                    TranscriptionError.TIMEOUT -> stringResource(CommonStrings.screen_room_voice_transcription_error_timeout)
                    TranscriptionError.UPSTREAM_ERROR,
                    TranscriptionError.UNKNOWN -> state.message.ifBlank { stringResource(CommonStrings.screen_room_voice_transcription_error) }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(ElementTheme.colors.bgSubtlePrimary)
                        .border(0.5.dp, ElementTheme.colors.borderCriticalSubtle, shape)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = CompoundIcons.ErrorSolid(),
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = ElementTheme.colors.textCriticalPrimary,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = errorText,
                            style = ElementTheme.typography.fontBodyXsMedium,
                            color = ElementTheme.colors.textCriticalPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.canRetry) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onTranscribeClick)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = CompoundIcons.Restart(),
                                    contentDescription = stringResource(CommonStrings.screen_room_voice_transcription_retry),
                                    modifier = Modifier.size(12.dp),
                                    tint = ElementTheme.colors.textActionAccent,
                                )
                                Text(
                                    text = stringResource(CommonStrings.screen_room_voice_transcription_retry),
                                    style = ElementTheme.typography.fontBodyXsMedium,
                                    color = ElementTheme.colors.textActionAccent,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
