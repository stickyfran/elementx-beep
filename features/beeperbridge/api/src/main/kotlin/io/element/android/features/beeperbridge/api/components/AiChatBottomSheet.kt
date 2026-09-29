/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.AiChatMessage
import io.element.android.features.beeperbridge.api.AiSummaryScope
import io.element.android.features.beeperbridge.api.AiSummaryState
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatBottomSheet(
    state: AiSummaryState,
    onSelectScope: (AiSummaryScope) -> Unit,
    onAskFollowUp: (String) -> Unit,
    onClearHistory: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboardManager = LocalClipboardManager.current
    var inputText by remember { mutableStateOf("") }
    var showRefreshMenu by remember { mutableStateOf(false) }

    val isQuerying = (state as? AiSummaryState.Success)?.isQuerying == true
    val isLoading = state is AiSummaryState.Loading
    val canSend = inputText.isNotBlank() && !isQuerying && !isLoading

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = false,
        modifier = modifier.imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ElementTheme.colors.bgActionSecondaryRest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CompoundIcons.Document(),
                            contentDescription = null,
                            tint = ElementTheme.colors.iconPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(id = CommonStrings.screen_ai_chat_title),
                            style = ElementTheme.typography.fontHeadingSmMedium,
                            color = ElementTheme.colors.textPrimary,
                        )
                        Text(
                            text = stringResource(id = CommonStrings.screen_ai_summary_private_notice),
                            style = ElementTheme.typography.fontBodyXsRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Options / Refresh menu button
                    Box {
                        IconButton(
                            onClick = { showRefreshMenu = true },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = CompoundIcons.Restart(),
                                contentDescription = stringResource(id = CommonStrings.screen_ai_chat_refresh),
                                tint = ElementTheme.colors.iconSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        DropdownMenu(
                            expanded = showRefreshMenu,
                            onDismissRequest = { showRefreshMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(id = CommonStrings.screen_ai_chat_refresh_all),
                                        style = ElementTheme.typography.fontBodyMdRegular,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = CompoundIcons.Document(),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showRefreshMenu = false
                                    onSelectScope(AiSummaryScope.ALL)
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(id = CommonStrings.screen_ai_chat_refresh_week),
                                        style = ElementTheme.typography.fontBodyMdRegular,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = CompoundIcons.Document(),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showRefreshMenu = false
                                    onSelectScope(AiSummaryScope.WEEK)
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(id = CommonStrings.screen_ai_chat_refresh_unread),
                                        style = ElementTheme.typography.fontBodyMdRegular,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = CompoundIcons.Document(),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showRefreshMenu = false
                                    onSelectScope(AiSummaryScope.UNREAD)
                                },
                            )
                            if (state is AiSummaryState.Success && (state.summary.isNotBlank() || state.conversation.isNotEmpty())) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(id = CommonStrings.screen_ai_chat_clear_history),
                                            style = ElementTheme.typography.fontBodyMdRegular,
                                            color = ElementTheme.colors.textCriticalPrimary,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = CompoundIcons.Delete(),
                                            contentDescription = null,
                                            tint = ElementTheme.colors.iconCriticalPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        showRefreshMenu = false
                                        onClearHistory()
                                    },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = CompoundIcons.Close(),
                            contentDescription = stringResource(id = CommonStrings.action_dismiss_summary),
                            tint = ElementTheme.colors.iconSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Body Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 440.dp)
            ) {
                when (state) {
                    is AiSummaryState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = ElementTheme.colors.iconAccentPrimary,
                                strokeWidth = 2.5.dp,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(id = CommonStrings.screen_ai_summary_generating),
                                style = ElementTheme.typography.fontBodyMdRegular,
                                color = ElementTheme.colors.textSecondary,
                            )
                        }
                    }

                    is AiSummaryState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = state.message,
                                style = ElementTheme.typography.fontBodyMdRegular,
                                color = ElementTheme.colors.textCriticalPrimary,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            TextButton(onClick = { onSelectScope(AiSummaryScope.WEEK) }) {
                                Text(text = "Reintentar")
                            }
                        }
                    }

                    is AiSummaryState.Idle -> {
                        AiChatIntro(onSelectScope = onSelectScope)
                    }

                    is AiSummaryState.Success -> {
                        if (state.summary.isBlank() && state.conversation.isEmpty()) {
                            AiChatIntro(onSelectScope = onSelectScope)
                        } else {
                            val listState = rememberLazyListState()

                            LaunchedEffect(state.conversation.size, state.isQuerying) {
                                val totalItems = (if (state.summary.isNotBlank()) 1 else 0) +
                                    state.conversation.size +
                                    (if (state.isQuerying) 1 else 0)
                                if (totalItems > 0) {
                                    listState.animateScrollToItem(totalItems - 1)
                                }
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            ) {
                                // Summary Item if present
                                if (state.summary.isNotBlank()) {
                                    item(key = "ai_summary_header") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(ElementTheme.colors.bgSubtleSecondary)
                                                .border(1.dp, ElementTheme.colors.borderDisabled, RoundedCornerShape(12.dp))
                                                .padding(14.dp),
                                        ) {
                                            Column {
                                                Text(
                                                    text = state.summary,
                                                    style = ElementTheme.typography.fontBodyMdRegular,
                                                    color = ElementTheme.colors.textPrimary,
                                                )
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                ) {
                                                    TextButton(
                                                        onClick = {
                                                            clipboardManager.setText(AnnotatedString(state.summary))
                                                        },
                                                    ) {
                                                        Icon(
                                                            imageVector = CompoundIcons.Copy(),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(14.dp),
                                                            tint = ElementTheme.colors.iconPrimary,
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = stringResource(id = CommonStrings.action_copy_summary),
                                                            style = ElementTheme.typography.fontBodyXsRegular,
                                                            color = ElementTheme.colors.textPrimary,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(12.dp))
                                    }
                                }

                                // Conversation items
                                items(state.conversation) { message ->
                                    AiChatBubble(message = message)
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                // Querying indicator
                                if (state.isQuerying) {
                                    item(key = "ai_querying_indicator") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                color = ElementTheme.colors.iconAccentPrimary,
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(id = CommonStrings.screen_ai_chat_querying),
                                                style = ElementTheme.typography.fontBodySmRegular,
                                                color = ElementTheme.colors.textSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Input Bar (Always accessible)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = stringResource(id = CommonStrings.screen_ai_chat_input_placeholder),
                            style = ElementTheme.typography.fontBodyMdRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true,
                    enabled = !isLoading && !isQuerying,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            val query = inputText.trim()
                            if (query.isNotEmpty() && !isLoading && !isQuerying) {
                                onAskFollowUp(query)
                                inputText = ""
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElementTheme.colors.borderInteractivePrimary,
                        unfocusedBorderColor = ElementTheme.colors.borderDisabled,
                    )
                )

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        val query = inputText.trim()
                        if (query.isNotEmpty() && !isLoading && !isQuerying) {
                            onAskFollowUp(query)
                            inputText = ""
                        }
                    },
                    enabled = canSend,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend)
                                ElementTheme.colors.bgActionPrimaryRest
                            else
                                ElementTheme.colors.bgActionPrimaryDisabled
                        ),
                ) {
                    Icon(
                        imageVector = CompoundIcons.Send(),
                        contentDescription = stringResource(id = CommonStrings.screen_ai_chat_ask_button),
                        tint = if (canSend)
                            ElementTheme.colors.iconOnSolidPrimary
                        else
                            ElementTheme.colors.iconDisabled,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChatIntro(
    onSelectScope: (AiSummaryScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = stringResource(id = CommonStrings.screen_ai_chat_intro_subtitle),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )

        ListItem(
            headlineContent = {
                Text(
                    text = stringResource(id = CommonStrings.screen_ai_summary_scope_all),
                    style = ElementTheme.typography.fontBodyLgRegular,
                    color = ElementTheme.colors.textPrimary,
                )
            },
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.Document())
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectScope(AiSummaryScope.ALL) }
        )

        ListItem(
            headlineContent = {
                Text(
                    text = stringResource(id = CommonStrings.screen_ai_summary_scope_week),
                    style = ElementTheme.typography.fontBodyLgRegular,
                    color = ElementTheme.colors.textPrimary,
                )
            },
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.Document())
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectScope(AiSummaryScope.WEEK) }
        )

        ListItem(
            headlineContent = {
                Text(
                    text = stringResource(id = CommonStrings.screen_ai_summary_scope_unread),
                    style = ElementTheme.typography.fontBodyLgRegular,
                    color = ElementTheme.colors.textPrimary,
                )
            },
            leadingContent = ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.Document())
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectScope(AiSummaryScope.UNREAD) }
        )
    }
}

@Composable
private fun AiChatBubble(
    message: AiChatMessage,
    modifier: Modifier = Modifier,
) {
    val isUser = message.role == AiChatMessage.Role.USER

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp,
                    )
                )
                .background(
                    if (isUser)
                        ElementTheme.colors.bgActionPrimaryRest.copy(alpha = 0.15f)
                    else
                        ElementTheme.colors.bgSubtleSecondary
                )
                .border(
                    width = 1.dp,
                    color = if (isUser) ElementTheme.colors.borderInteractivePrimary.copy(alpha = 0.3f) else ElementTheme.colors.borderDisabled,
                    shape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp,
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column {
                Text(
                    text = if (isUser) "Tú" else "Asistente Gemini",
                    style = ElementTheme.typography.fontBodyXsMedium,
                    color = if (isUser) ElementTheme.colors.textActionAccent else ElementTheme.colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.content,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textPrimary,
                )
            }
        }
    }
}
