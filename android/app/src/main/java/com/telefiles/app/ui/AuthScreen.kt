package com.telefiles.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.data.TdAuthState
import com.telefiles.app.ui.theme.DangerRed
import com.telefiles.app.ui.theme.Slate200
import com.telefiles.app.ui.theme.Slate50
import com.telefiles.app.ui.theme.Slate500
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.SuccessGreen
import com.telefiles.app.ui.theme.TelefilesBlue

@Composable
fun AuthScreen(
    state: TelefilesUiState,
    onSaveCredentials: (String, String) -> Unit,
    onScanQrFromPc: () -> Unit,
    onSendPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showCredsForm by remember(state.creds) { mutableStateOf(state.creds == null) }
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
                        text = "Direct Telegram cloud storage",
                        style = MaterialTheme.typography.labelMedium,
                        color = Slate500,
                    )
                }
            }
            TextButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Updates", fontSize = 12.sp)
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
                AnimatedContent(
                    targetState = state.authState,
                    transitionSpec = {
                        (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(180)))
                    },
                    label = "td_auth_step",
                ) { authStep ->
                    when (authStep) {
                        is TdAuthState.WaitCode -> {
                            Column {
                                Text("Enter Telegram code", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (authStep.phoneHint.isNotBlank())
                                        "Enter the 5-digit code sent to your Telegram app for ${authStep.phoneHint} (also shown on your PC if paired via QR)."
                                    else
                                        "Enter the 5-digit login code sent to your Telegram app.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate500,
                                )
                                Spacer(Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = code,
                                    onValueChange = { code = it },
                                    label = { Text("Verification code") },
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = { onSubmitCode(code) },
                                    enabled = !state.authLoading && code.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Verifying...")
                                    } else {
                                        Text("Verify & Open Drive", fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        is TdAuthState.WaitPassword -> {
                            Column {
                                Text("Two-step verification", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = buildString {
                                        append("Enter your Telegram cloud password.")
                                        if (!authStep.passwordHint.isNullOrBlank()) {
                                            append(" Hint: ${authStep.passwordHint}")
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
                                    onClick = { onSubmitPassword(password) },
                                    enabled = !state.authLoading && password.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Text("Unlock & Open Drive", fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        else -> {
                            Column {
                                Text("Sign in with Telegram", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Connects directly to Telegram with zero external server. Your folders & gallery sync automatically between PC and Mobile.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate500,
                                )

                                Spacer(Modifier.height(14.dp))

                                // Primary PC -> Mobile QR scanner option
                                Button(
                                    onClick = onScanQrFromPc,
                                    enabled = !state.authLoading,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Scan QR Code from PC", fontWeight = FontWeight.Medium)
                                }

                                Spacer(Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    HorizontalDivider(modifier = Modifier.weight(1f), color = Slate200)
                                    Text("  or sign in with phone  ", fontSize = 11.sp, color = Slate500)
                                    HorizontalDivider(modifier = Modifier.weight(1f), color = Slate200)
                                }
                                Spacer(Modifier.height(14.dp))

                                // Telegram API Credentials card
                                if (state.creds != null && !showCredsForm) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFFECFDF5),
                                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    "Telegram API ready (${state.creds.apiId.toString().take(3)}••••)",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color(0xFF065F46),
                                                )
                                            }
                                            TextButton(onClick = { showCredsForm = true }) {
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
                                            Text("Telegram API Credentials (One-time)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Slate900)
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                "Get api_id & api_hash from my.telegram.org/apps (or scan PC's Link Mobile QR above to fill automatically).",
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
                                                onClick = {
                                                    onSaveCredentials(apiIdInput, apiHashInput)
                                                    showCredsForm = false
                                                },
                                                enabled = apiIdInput.isNotBlank() && apiHashInput.isNotBlank(),
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(8.dp),
                                            ) {
                                                Text("Save API Credentials")
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))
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
                                Spacer(Modifier.height(12.dp))

                                OutlinedButton(
                                    onClick = { onSendPhone(phone) },
                                    enabled = !state.authLoading && phone.isNotBlank() && state.creds != null,
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Connecting to Telegram...")
                                    } else {
                                        Text("Continue with Phone", fontWeight = FontWeight.Medium)
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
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
            text = "Zero server · Up to 2 GB / file (4 GB Telegram Premium) · Auto-backup",
            fontSize = 11.sp,
            color = Slate500,
        )
    }
}
