package com.telefiles.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.data.QrBitmapUtil
import com.telefiles.app.ui.theme.DangerRed
import com.telefiles.app.ui.theme.Slate200
import com.telefiles.app.ui.theme.Slate50
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate700
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.SuccessGreen
import com.telefiles.app.ui.theme.TelefilesBlue

@Composable
fun AuthScreen(
    state: TelefilesUiState,
    onUpdateServerUrl: (String) -> Unit,
    onModeChange: (String) -> Unit,
    onLoginMethodChange: (LoginMethod) -> Unit,
    onRefreshQr: () -> Unit,
    onApproveSandboxQr: () -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onSendCode: (String) -> Unit,
    onVerifyCode: (String) -> Unit,
    onVerifyPassword: (String) -> Unit,
    onBackToPhone: () -> Unit,
) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showServerBox by remember(state.serverReachable) {
        mutableStateOf(state.serverReachable == false)
    }
    var serverInput by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var showCredsBox by remember(state.authConfig.telegramConfigured) {
        mutableStateOf(!state.authConfig.telegramConfigured)
    }
    var apiIdInput by remember { mutableStateOf("") }
    var apiHashInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Slate50)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Brand Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TelefilesBlue,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Telefiles",
                        style = MaterialTheme.typography.titleLarge,
                        color = Slate900,
                    )
                    Text(
                        text = when {
                            state.checkingServer -> "Checking server..."
                            state.serverReachable == true -> "Connected · ${state.serverUrl}"
                            state.serverReachable == false -> "Server unreachable — tap Server"
                            else -> "Telegram-backed cloud storage"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (state.serverReachable) {
                            true -> SuccessGreen
                            false -> DangerRed
                            null -> Slate500
                        },
                    )
                }
            }
            TextButton(onClick = { showServerBox = !showServerBox }) {
                Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Server", fontSize = 12.sp)
            }
        }

        AnimatedVisibility(visible = showServerBox) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Slate200),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Telefiles Server URL", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Slate900)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Use http://10.0.2.2:3001 on Android Emulator or http://<your-mac-ip>:3001 on a physical phone.",
                        fontSize = 12.sp,
                        color = Slate500,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = serverInput,
                        onValueChange = { serverInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("http://192.168.1.10:3001") },
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onUpdateServerUrl(serverInput) },
                        enabled = !state.checkingServer && serverInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        if (state.checkingServer) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Connecting...")
                        } else {
                            Text("Save & Connect")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                if (state.authStep == AuthStep.PHONE) {
                    // Mode toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Slate50, RoundedCornerShape(10.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ModeChip(
                            label = "Telegram",
                            selected = state.authMode == "telegram",
                            icon = Icons.Rounded.Phone,
                            modifier = Modifier.weight(1f),
                            onClick = { onModeChange("telegram") },
                        )
                        ModeChip(
                            label = "Local Sandbox",
                            selected = state.authMode == "sandbox",
                            icon = Icons.Rounded.Science,
                            modifier = Modifier.weight(1f),
                            onClick = { onModeChange("sandbox") },
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                }

                AnimatedContent(
                    targetState = state.authStep,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        (slideInHorizontally(tween(240)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(180)))
                    },
                    label = "auth_step",
                ) { step ->
                    when (step) {
                        AuthStep.PHONE -> {
                            Column {
                                Text(
                                    text = if (state.authMode == "telegram") "Sign in with Telegram" else "Sign in to Local Sandbox",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Slate900,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (state.authMode == "telegram")
                                        "Files are stored untouched in your private Telefiles Cloud channel (up to 2 GB standard / 4 GB Premium)."
                                    else
                                        "Try folders, uploads, gallery, and downloads locally without Telegram API keys.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate500,
                                )

                                if (state.authMode == "telegram") {
                                    Spacer(Modifier.height(14.dp))
                                    if (state.authConfig.telegramConfigured && !showCredsBox) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFFECFDF5),
                                            border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        tint = SuccessGreen,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        "API connected (${state.authConfig.apiIdPreview ?: "OK"})",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = Color(0xFF065F46),
                                                    )
                                                }
                                                TextButton(onClick = { showCredsBox = true }) {
                                                    Text("Edit", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Slate50,
                                            border = BorderStroke(1.dp, Slate200),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        Icons.Rounded.Settings,
                                                        contentDescription = null,
                                                        tint = TelefilesBlue,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        "Server Telegram API Credentials",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Slate900,
                                                    )
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    "Get api_id and api_hash from my.telegram.org/apps.",
                                                    fontSize = 11.sp,
                                                    color = Slate500,
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                OutlinedTextField(
                                                    value = apiIdInput,
                                                    onValueChange = { apiIdInput = it },
                                                    label = { Text("API ID") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                Spacer(Modifier.height(6.dp))
                                                OutlinedTextField(
                                                    value = apiHashInput,
                                                    onValueChange = { apiHashInput = it },
                                                    label = { Text("API Hash") },
                                                    singleLine = true,
                                                    visualTransformation = PasswordVisualTransformation(),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                OutlinedButton(
                                                    onClick = { onSaveCredentials(apiIdInput, apiHashInput) },
                                                    enabled = !state.authLoading && apiIdInput.isNotBlank() && apiHashInput.isNotBlank(),
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(8.dp),
                                                ) {
                                                    Text("Save API Credentials")
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                // Phone vs QR Code method selector
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Slate50, RoundedCornerShape(10.dp))
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ModeChip(
                                        label = "Phone Number",
                                        selected = state.loginMethod == LoginMethod.PHONE,
                                        icon = Icons.Rounded.Phone,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onLoginMethodChange(LoginMethod.PHONE) },
                                    )
                                    ModeChip(
                                        label = "QR Code",
                                        selected = state.loginMethod == LoginMethod.QR,
                                        icon = Icons.Rounded.QrCode2,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onLoginMethodChange(LoginMethod.QR) },
                                    )
                                }

                                Spacer(Modifier.height(16.dp))

                                if (state.loginMethod == LoginMethod.PHONE) {
                                    OutlinedTextField(
                                        value = phone,
                                        onValueChange = { phone = it },
                                        label = { Text("Telegram phone number") },
                                        placeholder = { Text("+1 415 555 0199") },
                                        leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(14.dp))

                                    Button(
                                        onClick = { onSendCode(phone) },
                                        enabled = !state.authLoading && phone.isNotBlank() &&
                                            (state.authMode == "sandbox" || state.authConfig.telegramConfigured),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        if (state.authLoading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text("Sending code...")
                                        } else {
                                            Text("Continue", fontWeight = FontWeight.Medium)
                                            Spacer(Modifier.width(6.dp))
                                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                } else {
                                    val qrBitmap = remember(state.qrUrl) {
                                        state.qrUrl?.let { QrBitmapUtil.encodeToBitmap(it, 512) }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Slate50,
                                        border = BorderStroke(1.dp, Slate200),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            if (state.qrLoading) {
                                                Box(
                                                    modifier = Modifier.size(200.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    CircularProgressIndicator(color = TelefilesBlue)
                                                }
                                            } else if (qrBitmap != null) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = Color.White,
                                                    border = BorderStroke(1.dp, Slate200),
                                                ) {
                                                    Image(
                                                        bitmap = qrBitmap.asImageBitmap(),
                                                        contentDescription = "Telegram login QR code",
                                                        modifier = Modifier.size(200.dp).padding(8.dp),
                                                    )
                                                }
                                            } else {
                                                Box(
                                                    modifier = Modifier.size(180.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.QrCode2,
                                                        contentDescription = null,
                                                        tint = Slate200,
                                                        modifier = Modifier.size(64.dp),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(10.dp))
                                            Text(
                                                text = state.qrStatusText.ifBlank {
                                                    "Open Telegram → Settings → Devices → Link Desktop Device"
                                                },
                                                fontSize = 12.sp,
                                                color = Slate500,
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (state.authMode == "sandbox" && state.qrId != null) {
                                            Button(
                                                onClick = onApproveSandboxQr,
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Text("Simulate Scan", fontSize = 13.sp)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = onRefreshQr,
                                            modifier = if (state.authMode == "sandbox") Modifier else Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Refresh QR", fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }

                        AuthStep.CODE -> {
                            Column {
                                TextButton(onClick = onBackToPhone) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Change number")
                                }
                                Text("Enter verification code", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = state.pendingSandboxHint
                                        ?: if (state.pendingIsViaApp)
                                            "Code sent to your Telegram app for ${state.pendingPhone}."
                                        else
                                            "Code sent to ${state.pendingPhone}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate500,
                                )
                                Spacer(Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = code,
                                    onValueChange = { code = it },
                                    label = { Text("Verification code") },
                                    placeholder = { Text(if (state.authMode == "sandbox") "123456" else "5-digit code") },
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = { onVerifyCode(code) },
                                    enabled = !state.authLoading && code.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text("Verifying...")
                                    } else {
                                        Text("Verify & Open Drive", fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        AuthStep.PASSWORD -> {
                            Column {
                                TextButton(onClick = onBackToPhone) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Start over")
                                }
                                Text("Two-step verification", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = buildString {
                                        append("Enter your Telegram cloud password.")
                                        if (!state.pendingPasswordHint.isNullOrBlank()) {
                                            append(" Hint: ${state.pendingPasswordHint}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate500,
                                )
                                Spacer(Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Cloud password") },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = { onVerifyPassword(password) },
                                    enabled = !state.authLoading && password.isNotEmpty(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Text("Unlock & Open Drive", fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.authError.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.authError,
                            color = DangerRed,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Max 2 GB / file (4 GB Telegram Premium) · Folder Gallery · Original downloads",
            fontSize = 11.sp,
            color = Slate500,
        )
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Color.White else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, Slate200) else null,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) TelefilesBlue else Slate500,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Slate900 else Slate700,
            )
        }
    }
}
