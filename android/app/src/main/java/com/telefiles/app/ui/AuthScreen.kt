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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.data.TdAuthState
import com.telefiles.app.ui.theme.LocalTelefilesColors
import com.telefiles.app.ui.theme.TelefilesBlue
import com.telefiles.app.ui.theme.TelefilesBlueDark
import com.telefiles.app.ui.theme.telefilesTextFieldColors

@Composable
fun AuthScreen(
    state: TelefilesUiState,
    onSaveCredentials: (String, String) -> Unit,
    onSendPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    val c = LocalTelefilesColors.current
    val fieldColors = telefilesTextFieldColors()

    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var showCredsForm by remember(state.creds) { mutableStateOf(state.creds == null) }
    var apiIdInput by remember { mutableStateOf("") }
    var apiHashInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Brand Header + Theme toggle + Updates
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            Brush.linearGradient(listOf(TelefilesBlue, TelefilesBlueDark)),
                            RoundedCornerShape(13.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Telefiles",
                        style = MaterialTheme.typography.headlineSmall,
                        color = c.textPrimary,
                    )
                    Text(
                        text = "Private Telegram Cloud Drive",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textMuted,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (c.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = if (c.isDark) "Switch to Light mode" else "Switch to Dark mode",
                        tint = c.textMuted,
                    )
                }
                TextButton(onClick = onCheckUpdates) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Updates", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            border = BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = if (c.isDark) 0.dp else 2.dp),
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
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
                                Text("Enter Telegram Code", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (authStep.phoneHint.isNotBlank())
                                        "Enter the 5-digit login code sent to your Telegram app for ${authStep.phoneHint}."
                                    else
                                        "Enter the 5-digit login code sent to your Telegram app.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(18.dp))
                                OutlinedTextField(
                                    value = code,
                                    onValueChange = { code = it },
                                    label = { Text("Verification code") },
                                    placeholder = { Text("12345") },
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 4.sp,
                                        color = c.textPrimary,
                                    ),
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = { onSubmitCode(code) },
                                    enabled = !state.authLoading && code.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Verifying...")
                                    } else {
                                        Text("Verify & Open Drive", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    }
                                }
                            }
                        }

                        is TdAuthState.WaitPassword -> {
                            Column {
                                Text("Two-Step Verification", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = buildString {
                                        append("Enter your Telegram cloud password to unlock your account.")
                                        if (!authStep.passwordHint.isNullOrBlank()) {
                                            append("\nHint: ${authStep.passwordHint}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(18.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Cloud password") },
                                    placeholder = { Text("Enter your password") },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                            Icon(
                                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                            )
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary),
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = { onSubmitPassword(password) },
                                    enabled = !state.authLoading && password.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Text("Unlock & Open Drive", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    }
                                }
                            }
                        }

                        else -> {
                            Column {
                                Text("Sign in with Telegram", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Connects directly to Telegram with zero external server. Your files stay private inside your own Telefiles Cloud channel.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(18.dp))

                                // Telegram API Credentials card (visible text so you always see what you're typing)
                                if (state.creds != null && !showCredsForm) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = c.successSoft,
                                        border = BorderStroke(1.dp, c.successBorder),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    "Telegram API connected (${state.creds.apiId.toString().take(4)}••)",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.successText,
                                                )
                                            }
                                            TextButton(onClick = { showCredsForm = true }) {
                                                Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
                                            }
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = c.surfaceMuted,
                                        border = BorderStroke(1.dp, c.border),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Text(
                                                "Telegram API Credentials (One-time setup)",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.textPrimary,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                "Create an app at my.telegram.org/apps to get your API ID & API Hash.",
                                                fontSize = 12.sp,
                                                color = c.textMuted,
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            OutlinedTextField(
                                                value = apiIdInput,
                                                onValueChange = { apiIdInput = it },
                                                label = { Text("API ID") },
                                                placeholder = { Text("e.g. 24159821") },
                                                singleLine = true,
                                                textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary),
                                                colors = fieldColors,
                                                shape = RoundedCornerShape(10.dp),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Spacer(Modifier.height(10.dp))
                                            OutlinedTextField(
                                                value = apiHashInput,
                                                onValueChange = { apiHashInput = it },
                                                label = { Text("API Hash") },
                                                placeholder = { Text("32-character hex hash") },
                                                singleLine = true,
                                                textStyle = TextStyle(fontSize = 14.sp, color = c.textPrimary),
                                                colors = fieldColors,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            Button(
                                                onClick = {
                                                    onSaveCredentials(apiIdInput, apiHashInput)
                                                    showCredsForm = false
                                                },
                                                enabled = apiIdInput.isNotBlank() && apiHashInput.isNotBlank(),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (c.isDark) c.accentButton else Color(0xFF0F172A),
                                                    contentColor = Color.White,
                                                ),
                                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Text("Save API Credentials", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(16.dp))
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    label = { Text("Telegram phone number") },
                                    placeholder = { Text("+880 1712 345678") },
                                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 16.sp, color = c.textPrimary),
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Include country code (e.g. +880, +1, +91, +44).",
                                    fontSize = 11.sp,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(16.dp))

                                Button(
                                    onClick = { onSendPhone(phone) },
                                    enabled = !state.authLoading && phone.isNotBlank() && state.creds != null,
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accentButton, contentColor = Color.White),
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Sending code...")
                                    } else {
                                        Text("Continue", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.authError.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.dangerSoft,
                        border = BorderStroke(1.dp, c.dangerBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.authError,
                            color = c.danger,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FeaturePill(
                icon = Icons.Rounded.CloudDone,
                label = "Up to 2 GB / file (4 GB Premium)",
                modifier = Modifier.weight(1f),
            )
            FeaturePill(
                icon = Icons.Rounded.Shield,
                label = "Direct to Telegram · Zero server",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FeaturePill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalTelefilesColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 11.sp, color = c.textMuted, lineHeight = 14.sp)
        }
    }
}
