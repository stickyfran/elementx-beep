/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.AgentChatMessage
import io.element.android.features.beeperbridge.api.BeeperMcpControlService
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GlobalAiMcpBottomSheet(
    service: BeeperMcpControlService,
    allowWriteActions: Boolean,
    onOpenControlCenter: (openGoogleLogin: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val messages by service.conversationFlow.collectAsState()
    val isQuerying by service.isQueryingFlow.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inputText by remember { mutableStateOf("") }

    val quickPrompts = remember {
        listOf(
            "¿Qué mensajes sin leer tengo?",
            "Resumí mis chats de hoy",
            "Buscá a Rafa",
            "¿Qué pendientes tengo en mis chats?",
        )
    }

    fun send(text: String) {
        val q = text.trim()
        if (q.isEmpty() || isQuerying) return
        inputText = ""
        scope.launch {
            service.askAgent(query = q, allowWriteActions = allowWriteActions)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = remember { aiSparkleIcon() },
                    contentDescription = null,
                    tint = ElementTheme.colors.textActionAccent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Asistente IA · MCP",
                        style = ElementTheme.typography.fontHeadingSmMedium,
                        color = ElementTheme.colors.textPrimary,
                    )
                    Text(
                        text = if (allowWriteActions) "Lectura y acciones habilitadas" else "Solo lectura",
                        style = ElementTheme.typography.fontBodyXsRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
                IconButton(onClick = { onOpenControlCenter(false) }) {
                    Icon(imageVector = CompoundIcons.Settings(), contentDescription = "Centro de Control IA")
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = { service.clearAgentConversation() }) {
                        Icon(imageVector = CompoundIcons.Delete(), contentDescription = "Limpiar conversación")
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = CompoundIcons.Close(), contentDescription = "Cerrar")
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = ElementTheme.colors.borderInteractiveSecondary,
            )

            // Conversation or quick chips
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Preguntame o pedime lo que quieras sobre tus chats, contactos, no leídos, fusiones o etiquetas.",
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickPrompts.forEach { prompt ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = ElementTheme.colors.bgSubtleSecondary,
                                modifier = Modifier.clickable { send(prompt) },
                            ) {
                                Text(
                                    text = prompt,
                                    style = ElementTheme.typography.fontBodySmMedium,
                                    color = ElementTheme.colors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(messages, key = { it.id }) { msg ->
                        AgentMessageBubble(
                            msg = msg,
                            onLoginClick = { onOpenControlCenter(true) },
                        )
                    }
                    if (isQuerying) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = 6.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = ElementTheme.colors.textActionAccent,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Consultando herramientas MCP...",
                                    style = ElementTheme.typography.fontBodySmRegular,
                                    color = ElementTheme.colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Input bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Pedile algo a la IA sobre tus chats...") },
                    maxLines = 3,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                )
                IconButton(
                    onClick = { send(inputText) },
                    enabled = inputText.isNotBlank() && !isQuerying,
                ) {
                    Icon(
                        imageVector = CompoundIcons.Send(),
                        contentDescription = "Enviar",
                        tint = if (inputText.isNotBlank() && !isQuerying) {
                            ElementTheme.colors.textActionAccent
                        } else {
                            ElementTheme.colors.iconDisabled
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentMessageBubble(
    msg: AgentChatMessage,
    onLoginClick: () -> Unit,
) {
    val alignment = if (msg.isUser) Alignment.End else Alignment.Start
    val bubbleColor = if (msg.isUser) {
        ElementTheme.colors.textActionAccent.copy(alpha = 0.16f)
    } else {
        ElementTheme.colors.bgSubtleSecondary
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment,
    ) {
        if (msg.toolsUsed.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                msg.toolsUsed.forEach { trace ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ElementTheme.colors.bgSubtlePrimary,
                    ) {
                        Text(
                            text = "⚡ ${trace.tool}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = ElementTheme.colors.textActionAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .background(bubbleColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = msg.text,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textPrimary,
                )
                if (msg.requiresGoogleLogin) {
                    Button(onClick = onLoginClick) {
                        Text("Iniciar sesión en Google")
                    }
                }
            }
        }
    }
}
