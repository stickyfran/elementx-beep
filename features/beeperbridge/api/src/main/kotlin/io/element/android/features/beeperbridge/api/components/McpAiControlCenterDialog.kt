/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperMcpControlService
import io.element.android.features.beeperbridge.api.McpControlStatus
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpAiControlCenterDialog(
    service: BeeperMcpControlService,
    allowWriteActions: Boolean,
    onAllowWriteActionsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    initialOpenGoogleLogin: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current

    var status by remember { mutableStateOf<McpControlStatus?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isSavingCookies by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var showToken by remember { mutableStateOf(false) }
    var showManualCookies by remember { mutableStateOf(false) }
    var showGoogleWebView by remember { mutableStateOf(initialOpenGoogleLogin) }
    var manualPsid by remember { mutableStateOf("") }
    var manualPsidts by remember { mutableStateOf("") }
    var isSavingModel by remember { mutableStateOf(false) }

    fun refreshStatus() {
        scope.launch {
            isLoading = true
            val res = service.fetchStatus()
            res.onSuccess { status = it }
                .onFailure { feedbackMessage = "No se pudo consultar el estado: ${it.message}" }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshStatus()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Centro de Control IA & MCP",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(imageVector = CompoundIcons.Close(), contentDescription = "Cerrar")
                        }
                    },
                    actions = {
                        IconButton(onClick = { refreshStatus() }, enabled = !isLoading) {
                            Icon(imageVector = CompoundIcons.Restart(), contentDescription = "Actualizar")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (feedbackMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElementTheme.colors.bgSubtlePrimary,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = feedbackMessage.orEmpty(),
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = ElementTheme.colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { feedbackMessage = null },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = CompoundIcons.Close(),
                                    contentDescription = "Cerrar aviso",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                // Card 1: Google Gemini Web session
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = ElementTheme.colors.bgSubtleSecondary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Sesión Google Gemini Web",
                                style = ElementTheme.typography.fontHeadingSmMedium,
                                color = ElementTheme.colors.textPrimary,
                            )
                            StatusPill(
                                cookieStatus = status?.cookieStatus,
                                isLoading = isLoading,
                            )
                        }

                        Text(
                            text = "Motor soberano del bot de IA y del agente MCP. Si Google cierra la sesión, iniciá sesión acá para renovar las cookies automáticamente.",
                            style = ElementTheme.typography.fontBodySmRegular,
                            color = ElementTheme.colors.textSecondary,
                        )

                        val reason = status?.lastError
                        if (!reason.isNullOrBlank() && status?.cookieStatus != "valid") {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFB3261E).copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Motivo: $reason",
                                    style = ElementTheme.typography.fontBodySmMedium,
                                    color = Color(0xFFE53935),
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        if (status != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CookieCheckChip(label = "1PSID", ok = status!!.hasPsid)
                                CookieCheckChip(label = "1PSIDTS", ok = status!!.hasPsidts)
                            }
                        }

                        Button(
                            onClick = { showGoogleWebView = true },
                            enabled = !isSavingCookies,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isSavingCookies) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Guardando y validando...")
                            } else {
                                Icon(
                                    imageVector = CompoundIcons.WebBrowser(),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Iniciar sesión en Google (Auto-captura)")
                            }
                        }

                        Text(
                            text = if (showManualCookies) "Ocultar pegado manual de cookies" else "Pegar cookies manualmente",
                            style = ElementTheme.typography.fontBodySmMedium,
                            color = ElementTheme.colors.textActionAccent,
                            modifier = Modifier
                                .clickable { showManualCookies = !showManualCookies }
                                .padding(vertical = 2.dp),
                        )

                        AnimatedVisibility(visible = showManualCookies) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = manualPsid,
                                    onValueChange = { manualPsid = it },
                                    label = { Text("__Secure-1PSID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = manualPsidts,
                                    onValueChange = { manualPsidts = it },
                                    label = { Text("__Secure-1PSIDTS") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            isSavingCookies = true
                                            val res = service.updateGoogleCookies(
                                                psid = manualPsid,
                                                psidts = manualPsidts,
                                            )
                                            res.onSuccess {
                                                status = it
                                                feedbackMessage = if (it.ok) {
                                                    "Cookies guardadas y sesión de Google validada."
                                                } else {
                                                    "No se pudo validar: ${it.lastError ?: "cookies inválidas"}"
                                                }
                                            }.onFailure {
                                                feedbackMessage = "Error guardando cookies: ${it.message}"
                                            }
                                            isSavingCookies = false
                                        }
                                    },
                                    enabled = manualPsid.isNotBlank() && !isSavingCookies,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Guardar cookies manualmente")
                                }
                            }
                        }
                    }
                }

                // Card 1.5: Gemini Web Model & Thinking Level
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = ElementTheme.colors.bgSubtleSecondary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val selectedModel = status?.webModel ?: "helium"
                    val selectedThinking = status?.thinkingLevel ?: "low"
                    val models = listOf(
                        "auto" to "Automático",
                        "helium" to "Helium",
                        "neon" to "Neon",
                    )
                    val thinkingLevels = listOf(
                        "low" to "Bajo",
                        "medium" to "Medio",
                        "high" to "Alto",
                    )

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Modelo Gemini Web",
                            style = ElementTheme.typography.fontHeadingSmMedium,
                            color = ElementTheme.colors.textPrimary,
                        )
                        Text(
                            text = "Se guarda en el servidor y se aplica al bot y al agente MCP (el protocolo v1/processSession de Google se mapeará desde la versión Rust).",
                            style = ElementTheme.typography.fontBodyXsRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            models.forEach { (key, label) ->
                                val active = selectedModel == key
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) ElementTheme.colors.textActionAccent else ElementTheme.colors.bgSubtlePrimary,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = !isSavingModel) {
                                            scope.launch {
                                                isSavingModel = true
                                                service.updateModelConfig(key, selectedThinking)
                                                    .onSuccess {
                                                        status = it
                                                        feedbackMessage = "Modelo actualizado a $label."
                                                    }
                                                    .onFailure {
                                                        feedbackMessage = "Error actualizando modelo: ${it.message}"
                                                    }
                                                isSavingModel = false
                                            }
                                        },
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) Color.White else ElementTheme.colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = selectedModel == "helium" || selectedModel == "neon") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Nivel de pensamiento",
                                    style = ElementTheme.typography.fontBodySmMedium,
                                    color = ElementTheme.colors.textSecondary,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    thinkingLevels.forEach { (key, label) ->
                                        val active = selectedThinking == key
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (active) ElementTheme.colors.textActionAccent else ElementTheme.colors.bgSubtlePrimary,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable(enabled = !isSavingModel) {
                                                    scope.launch {
                                                        isSavingModel = true
                                                        service.updateModelConfig(selectedModel, key)
                                                            .onSuccess {
                                                                status = it
                                                                feedbackMessage = "Pensamiento actualizado a $label."
                                                            }
                                                            .onFailure {
                                                                feedbackMessage = "Error actualizando nivel: ${it.message}"
                                                            }
                                                        isSavingModel = false
                                                    }
                                                },
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(vertical = 7.dp),
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (active) Color.White else ElementTheme.colors.textPrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 2: OpenCode & MCP Token / Config
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = ElementTheme.colors.bgSubtleSecondary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val hs = status?.homeserverUrl ?: "https://francomusco.duckdns.org"
                    val uid = status?.userId ?: "@franco:francomusco.duckdns.org"
                    val token = status?.accessToken.orEmpty()

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = CompoundIcons.Key(),
                                contentDescription = null,
                                tint = ElementTheme.colors.iconPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Token y Config MCP (OpenCode)",
                                style = ElementTheme.typography.fontHeadingSmMedium,
                                color = ElementTheme.colors.textPrimary,
                            )
                        }

                        InfoRow(label = "Homeserver", value = hs)
                        InfoRow(label = "Usuario", value = uid)

                        HorizontalDivider(color = ElementTheme.colors.borderInteractiveSecondary)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "MATRIX_ACCESS_TOKEN",
                                    style = ElementTheme.typography.fontBodyXsMedium,
                                    color = ElementTheme.colors.textSecondary,
                                )
                                Text(
                                    text = when {
                                        token.isBlank() -> "(sin token)"
                                        showToken -> token
                                        else -> "••••••••••••••••••••••••"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = ElementTheme.colors.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    imageVector = if (showToken) CompoundIcons.VisibilityOff() else CompoundIcons.VisibilityOn(),
                                    contentDescription = if (showToken) "Ocultar token" else "Mostrar token",
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(token))
                                    feedbackMessage = "Token copiado al portapapeles."
                                },
                                enabled = token.isNotBlank(),
                            ) {
                                Icon(
                                    imageVector = CompoundIcons.Copy(),
                                    contentDescription = "Copiar token",
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val openCodeJson = buildOpenCodeConfigJson(hs, uid, token)
                                clipboardManager.setText(AnnotatedString(openCodeJson))
                                feedbackMessage = "Configuración opencode.json copiada."
                            },
                            enabled = token.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(imageVector = CompoundIcons.Code(), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copiar config OpenCode (opencode.json)")
                        }

                        OutlinedButton(
                            onClick = {
                                val mcpJson = buildMcpConfigJson(hs, uid, token)
                                clipboardManager.setText(AnnotatedString(mcpJson))
                                feedbackMessage = "Configuración mcp_config.json copiada."
                            },
                            enabled = token.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(imageVector = CompoundIcons.Copy(), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copiar config MCP (mcp_config.json)")
                        }

                        OutlinedButton(
                            onClick = {
                                val envText = "MATRIX_HOMESERVER=$hs\nMATRIX_USER_ID=$uid\nMATRIX_ACCESS_TOKEN=$token\n"
                                clipboardManager.setText(AnnotatedString(envText))
                                feedbackMessage = "Variables .env copiadas."
                            },
                            enabled = token.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Copiar .env para element-mcp")
                        }
                    }
                }

                // Card 3: Agent permissions
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = ElementTheme.colors.bgSubtleSecondary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Permitir acciones del agente",
                                style = ElementTheme.typography.fontBodyLgMedium,
                                color = ElementTheme.colors.textPrimary,
                            )
                            Text(
                                text = "Enviar mensajes, marcar leídos, fusionar contactos y asignar etiquetas.",
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = ElementTheme.colors.textSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = allowWriteActions,
                            onCheckedChange = onAllowWriteActionsChange,
                        )
                    }
                }
            }
        }
    }

    if (showGoogleWebView) {
        GoogleGeminiLoginWebViewDialog(
            onDismiss = { showGoogleWebView = false },
            onCookiesCaptured = { rawCookies ->
                showGoogleWebView = false
                scope.launch {
                    isSavingCookies = true
                    val res = service.updateGoogleCookies(
                        psid = "",
                        psidts = "",
                        rawCookieHeader = rawCookies,
                    )
                    res.onSuccess {
                        status = it
                        feedbackMessage = if (it.ok) {
                            "Sesión de Google capturada y conectada al bot."
                        } else {
                            "Cookies capturadas pero Google rechazó la sesión: ${it.lastError ?: "reintentá"}"
                        }
                    }.onFailure {
                        feedbackMessage = "Error enviando cookies al servidor: ${it.message}"
                    }
                    isSavingCookies = false
                }
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoogleGeminiLoginWebViewDialog(
    onDismiss: () -> Unit,
    onCookiesCaptured: (rawCookies: String) -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var alreadyCaptured by remember { mutableStateOf(false) }

    fun tryCapture(): Boolean {
        val cookies = runCatching {
            CookieManager.getInstance().getCookie("https://gemini.google.com")
        }.getOrNull().orEmpty()
        if (cookies.contains("__Secure-1PSID=") && cookies.contains("__Secure-1PSIDTS=")) {
            if (!alreadyCaptured) {
                alreadyCaptured = true
                onCookiesCaptured(cookies)
            }
            return true
        }
        return false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Iniciar sesión en Google", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(imageVector = CompoundIcons.Close(), contentDescription = "Cancelar")
                        }
                    },
                    actions = {
                        Button(
                            onClick = {
                                val cookies = runCatching {
                                    CookieManager.getInstance().getCookie("https://gemini.google.com")
                                }.getOrNull().orEmpty()
                                onCookiesCaptured(cookies)
                            },
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Text("Capturar ahora")
                        }
                    },
                )
            },
        ) { padding ->
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (url != null && url.contains("gemini.google.com")) {
                                    tryCapture()
                                }
                            }
                        }
                        loadUrl("https://gemini.google.com/")
                        webViewRef = this
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
        }
    }
}

@Composable
private fun StatusPill(
    cookieStatus: String?,
    isLoading: Boolean,
) {
    val (label, color) = when {
        isLoading -> "Consultando..." to Color(0xFF78909C)
        cookieStatus == "valid" -> "Conectado" to Color(0xFF2E7D32)
        cookieStatus == "expired" -> "Deslogueado" to Color(0xFFC62828)
        cookieStatus == "error" -> "Error" to Color(0xFFEF6C00)
        else -> "Sin configurar" to Color(0xFF757575)
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.16f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
        }
    }
}

@Composable
private fun CookieCheckChip(label: String, ok: Boolean) {
    val color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
    ) {
        Text(
            text = "${if (ok) "✓" else "✗"} $label",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = ElementTheme.typography.fontBodyXsMedium,
            color = ElementTheme.colors.textSecondary,
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = ElementTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun buildOpenCodeConfigJson(homeserver: String, userId: String, token: String): String {
    val root = JSONObject().apply {
        put("\$schema", "https://opencode.ai/config.json")
        put(
            "mcp",
            JSONObject().put(
                "element-matrix",
                JSONObject().apply {
                    put("type", "local")
                    put(
                        "command",
                        JSONArray().apply {
                            put("/home/kes/Documentos/Programando/elementx-beep/tools/element-mcp/.venv/bin/python")
                            put("/home/kes/Documentos/Programando/elementx-beep/tools/element-mcp/server.py")
                        },
                    )
                    put(
                        "environment",
                        JSONObject().apply {
                            put("MATRIX_HOMESERVER", homeserver)
                            put("MATRIX_USER_ID", userId)
                            put("MATRIX_ACCESS_TOKEN", token)
                        },
                    )
                    put("enabled", true)
                },
            ),
        )
    }
    return root.toString(2)
}

private fun buildMcpConfigJson(homeserver: String, userId: String, token: String): String {
    val root = JSONObject().apply {
        put(
            "mcpServers",
            JSONObject().put(
                "element-matrix",
                JSONObject().apply {
                    put("command", "/home/kes/Documentos/Programando/elementx-beep/tools/element-mcp/.venv/bin/python")
                    put(
                        "args",
                        JSONArray().put("/home/kes/Documentos/Programando/elementx-beep/tools/element-mcp/server.py"),
                    )
                    put(
                        "env",
                        JSONObject().apply {
                            put("MATRIX_HOMESERVER", homeserver)
                            put("MATRIX_USER_ID", userId)
                            put("MATRIX_ACCESS_TOKEN", token)
                        },
                    )
                },
            ),
        )
    }
    return root.toString(2)
}
