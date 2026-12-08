package com.telefiles.app.ui

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefiles.app.R
import com.telefiles.app.data.TdAuthState
import com.telefiles.app.ui.theme.LocalTelefilesColors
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
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Brainly-style quiet top header with flat solid brand mark + circular controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF111114),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_telefiles_mark),
                            contentDescription = "Telefiles",
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Telefiles",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.textPrimary,
                    )
                    Text(
                        text = "Private Telegram cloud drive",
                        fontSize = 12.sp,
                        color = c.textMuted,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onToggleTheme,
                    shape = CircleShape,
                    color = c.surface,
                    shadowElevation = if (c.isDark) 0.dp else 2.dp,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (c.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Toggle theme",
                            tint = c.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Surface(
                    onClick = onCheckUpdates,
                    shape = CircleShape,
                    color = c.surface,
                    shadowElevation = if (c.isDark) 0.dp else 2.dp,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Check updates",
                            tint = c.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(28.dp))

        // Brainly iOS-inspired elevated white onboarding card with borderless pill inputs & full-pill ink CTAs
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = c.surface,
            shadowElevation = if (c.isDark) 0.dp else 3.dp,
            border = BorderStroke(1.dp, c.border),
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                AnimatedContent(
                    targetState = state.authState,
                    transitionSpec = {
                        (slideInHorizontally(tween(280, easing = TelefilesMotion.SmoothOut)) { it / 5 } + fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(220)) { -it / 5 } + fadeOut(tween(180)))
                    },
                    label = "td_auth_step",
                ) { authStep ->
                    when (authStep) {
                        is TdAuthState.WaitCode -> {
                            Column {
                                Text("Enter Telegram code", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (authStep.phoneHint.isNotBlank())
                                        "Enter the 5-digit code sent to your Telegram app for ${authStep.phoneHint}"
                                    else
                                        "Enter the 5-digit code sent to your Telegram app",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(20.dp))
                                OutlinedTextField(
                                    value = code,
                                    onValueChange = { code = it },
                                    placeholder = { Text("12345", color = c.placeholder) },
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 4.sp,
                                        color = c.textPrimary,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(999.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = { onSubmitCode(code) },
                                    enabled = !state.authLoading && code.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = c.primaryButtonBg,
                                        contentColor = c.primaryButtonText,
                                    ),
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = c.primaryButtonText, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Verifying", color = c.primaryButtonText)
                                    } else {
                                        Text("Verify and open drive", fontWeight = FontWeight.Medium, fontSize = 15.sp, color = c.primaryButtonText)
                                    }
                                }
                            }
                        }

                        is TdAuthState.WaitPassword -> {
                            Column {
                                Text("Two-step verification", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = buildString {
                                        append("Enter your Telegram cloud password")
                                        if (!authStep.passwordHint.isNullOrBlank()) {
                                            append(" · Hint: ${authStep.passwordHint}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(20.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    placeholder = { Text("Cloud password", color = c.placeholder) },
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
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = { onSubmitPassword(password) },
                                    enabled = !state.authLoading && password.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = c.primaryButtonBg,
                                        contentColor = c.primaryButtonText,
                                    ),
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = c.primaryButtonText, strokeWidth = 2.dp)
                                    } else {
                                        Text("Continue", fontWeight = FontWeight.Medium, fontSize = 15.sp, color = c.primaryButtonText)
                                    }
                                }
                            }
                        }

                        else -> {
                            Column {
                                Text("Sign in with Telegram", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Connects directly to your own Telegram account with no external server",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(20.dp))

                                if (state.creds != null && !showCredsForm) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = c.mintSoft,
                                        border = BorderStroke(1.dp, c.mintBorder),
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
                                                    "API connected (${state.creds.apiId.toString().take(4)}••)",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.mintText,
                                                )
                                            }
                                            TextButton(onClick = { showCredsForm = true }) {
                                                Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                                            }
                                        }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            "Telegram API credentials (one-time setup at my.telegram.org/apps)",
                                            fontSize = 12.sp,
                                            color = c.textMuted,
                                        )
                                        OutlinedTextField(
                                            value = apiIdInput,
                                            onValueChange = { apiIdInput = it },
                                            placeholder = { Text("API ID · e.g. 24159821", color = c.placeholder) },
                                            singleLine = true,
                                            textStyle = TextStyle(fontSize = 15.sp, color = c.textPrimary, fontFeatureSettings = "tnum"),
                                            colors = fieldColors,
                                            shape = RoundedCornerShape(999.dp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        OutlinedTextField(
                                            value = apiHashInput,
                                            onValueChange = { apiHashInput = it },
                                            placeholder = { Text("API Hash · 32 characters", color = c.placeholder) },
                                            singleLine = true,
                                            textStyle = TextStyle(fontSize = 14.sp, color = c.textPrimary),
                                            colors = fieldColors,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Surface(
                                            onClick = {
                                                if (apiIdInput.isNotBlank() && apiHashInput.isNotBlank()) {
                                                    onSaveCredentials(apiIdInput, apiHashInput)
                                                    showCredsForm = false
                                                }
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = c.surfacePill,
                                            modifier = Modifier.fillMaxWidth().height(44.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("Save API credentials", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textPrimary)
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(16.dp))
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    placeholder = { Text("Phone number · e.g. +8801712345678", color = c.placeholder) },
                                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 16.sp, color = c.textPrimary, fontFeatureSettings = "tnum"),
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(999.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(16.dp))

                                Button(
                                    onClick = { onSendPhone(phone) },
                                    enabled = !state.authLoading && phone.isNotBlank() && state.creds != null,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = c.primaryButtonBg,
                                        contentColor = c.primaryButtonText,
                                    ),
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    if (state.authLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = c.primaryButtonText, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Sending code", color = c.primaryButtonText)
                                    } else {
                                        Text("Continue", fontWeight = FontWeight.Medium, fontSize = 15.sp, color = c.primaryButtonText)
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = c.primaryButtonText, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.authError.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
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

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Up to 2 GB per file (4 GB Premium) · Stored directly in Telegram",
            fontSize = 12.sp,
            color = c.textMuted,
        )
    }
}
