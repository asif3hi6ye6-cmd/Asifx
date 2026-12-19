package com.example.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.google.firebase.auth.PhoneAuthProvider

private enum class AuthMode(val label: String) {
    LOG_IN("Log In"),
    SIGN_UP("Sign Up"),
}

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    isOnline: Boolean = true,
    onRetryConnectivity: () -> Unit = {},
    onSkipOrClose: (() -> Unit)? = null,
    promptReason: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var authMode by remember(promptReason) {
        mutableStateOf(if (!promptReason.isNullOrBlank()) AuthMode.SIGN_UP else AuthMode.LOG_IN)
    }
    var creatorNameInput by remember { mutableStateOf("") }
    var creatorHandleInput by remember { mutableStateOf("") }

    var showGmailInputPanel by remember { mutableStateOf(false) }
    var gmailAddressInput by remember { mutableStateOf("") }

    var showSimOtpPanel by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var activeVerificationId by remember { mutableStateOf<String?>(null) }
    var activeResendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var sentPhoneDisplay by remember { mutableStateOf("") }

    var busyProvider by remember { mutableStateOf<AuthProviderChoice?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val optionalSignUpName = if (authMode == AuthMode.SIGN_UP) creatorNameInput.trim().ifBlank { null } else null
    val optionalSignUpHandle = if (authMode == AuthMode.SIGN_UP) creatorHandleInput.trim().ifBlank { null } else null

    LaunchedEffect(Unit) {
        if (resolvePendingOAuthIfPresent(optionalSignUpName, optionalSignUpHandle)) {
            onAuthSuccess()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && busyProvider != null) {
                busyProvider = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isAnyBusy = busyProvider != null

    if (onSkipOrClose != null) {
        androidx.activity.compose.BackHandler(enabled = !isAnyBusy, onBack = onSkipOrClose)
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = YtRed,
        unfocusedBorderColor = YtSurfaceVariant,
        focusedTextColor = YtTextPrimary,
        unfocusedTextColor = YtTextPrimary,
        focusedLabelColor = YtTextSecondary,
        unfocusedLabelColor = YtTextSecondary,
        focusedContainerColor = YtSurface,
        unfocusedContainerColor = YtSurface,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A0509), YtBackground, YtBackground)
                )
            )
            .safeDrawingPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (onSkipOrClose != null) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { if (!isAnyBusy) onSkipOrClose() },
                        color = YtSurfaceVariant,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .testTag("auth_skip_button"),
                    ) {
                        Text(
                            text = "Continue without login",
                            color = YtTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_splash_hero),
                    contentDescription = "StreamTube Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(24.dp)),
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "StreamTube",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = YtTextPrimary,
                )

                if (!promptReason.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = YtSurfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_prompt_reason_banner"),
                    ) {
                        Text(
                            text = promptReason,
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }

                if (!isOnline) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = Color(0xFF2D1B0E),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFFFFB300).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .testTag("auth_no_internet_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudOff,
                                    contentDescription = "No Internet",
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "No Internet — Turn on data or Wi-Fi to sign in",
                                    color = YtTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Surface(
                                onClick = onRetryConnectivity,
                                color = YtSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Retry",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Clean Log In / Sign Up Switcher
                Surface(
                    color = YtSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, YtSurfaceVariant, RoundedCornerShape(16.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AuthMode.entries.forEach { mode ->
                            val selected = authMode == mode
                            Surface(
                                onClick = {
                                    if (!isAnyBusy) {
                                        authMode = mode
                                        errorMessage = null
                                        statusMessage = null
                                    }
                                },
                                color = if (selected) YtRed else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("auth_mode_${mode.name.lowercase()}"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = mode.label,
                                        color = if (selected) Color.White else YtTextSecondary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                if (authMode == AuthMode.SIGN_UP) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = creatorNameInput,
                        onValueChange = { creatorNameInput = it },
                        label = { Text("Creator / Channel Name (Optional)") },
                        placeholder = { Text("Enter your channel name") },
                        leadingIcon = {
                            Icon(Icons.Filled.Person, contentDescription = null, tint = YtTextSecondary)
                        },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("signup_channel_name_input"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = creatorHandleInput,
                        onValueChange = { creatorHandleInput = it },
                        label = { Text("@TikTok or Creator Handle (Optional)") },
                        placeholder = { Text("@your_tiktok_handle") },
                        leadingIcon = {
                            Icon(Icons.Filled.AlternateEmail, contentDescription = null, tint = YtTextSecondary)
                        },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("signup_tiktok_handle_input"),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                val actionPrefix = if (authMode == AuthMode.SIGN_UP) "Sign up" else "Log in"

                // 1) Primary Gmail / Google One-Tap Sign Up / Log In
                GoogleSignInButton(
                    buttonLabel = "$actionPrefix with Gmail / Google",
                    customDisplayName = optionalSignUpName,
                    customHandle = optionalSignUpHandle,
                    enabled = !isAnyBusy || busyProvider == AuthProviderChoice.GOOGLE,
                    isBusyExternally = isAnyBusy && busyProvider != AuthProviderChoice.GOOGLE,
                    onLoadingChanged = { loading ->
                        busyProvider = if (loading) AuthProviderChoice.GOOGLE else null
                    },
                    onAuthSuccess = {
                        errorMessage = null
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        errorMessage = msg
                    },
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 2) Direct Gmail Address Option (opens Google Account / Gmail Sign Up in Browser with email hint)
                SocialProviderButton(
                    provider = AuthProviderChoice.GMAIL_WEB,
                    label = if (showGmailInputPanel) "Hide Gmail ID Form" else "$actionPrefix with Gmail Address",
                    containerColor = Color(0xFF231819),
                    contentColor = Color.White,
                    borderColor = YtRed.copy(alpha = 0.7f),
                    isLoading = busyProvider == AuthProviderChoice.GMAIL_WEB,
                    enabled = !isAnyBusy,
                    onClick = {
                        errorMessage = null
                        statusMessage = null
                        showGmailInputPanel = !showGmailInputPanel
                        if (showGmailInputPanel) showSimOtpPanel = false
                    },
                    modifier = Modifier.testTag("gmail_address_toggle_button"),
                )

                if (showGmailInputPanel) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, YtRed.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = gmailAddressInput,
                                onValueChange = {
                                    gmailAddressInput = it
                                    errorMessage = null
                                },
                                label = { Text("Your Gmail Address") },
                                placeholder = { Text("example@gmail.com") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Email, contentDescription = null, tint = YtRed)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                colors = fieldColors,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gmail_address_input"),
                            )
                            Button(
                                onClick = {
                                    val cleanEmail = gmailAddressInput.trim()
                                    if (!isValidGmailOrEmailInput(cleanEmail)) {
                                        errorMessage = "Enter a valid Gmail address (e.g. name@gmail.com)."
                                        return@Button
                                    }
                                    errorMessage = null
                                    statusMessage = null
                                    busyProvider = AuthProviderChoice.GMAIL_WEB
                                    onOAuthProviderSignInClicked(
                                        context = context,
                                        provider = AuthProviderChoice.GMAIL_WEB,
                                        customDisplayName = optionalSignUpName,
                                        customHandle = optionalSignUpHandle,
                                        loginHintEmail = cleanEmail,
                                        onAuthSuccess = {
                                            busyProvider = null
                                            errorMessage = null
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg ->
                                            busyProvider = null
                                            errorMessage = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = { busyProvider = null },
                                    )
                                },
                                enabled = !isAnyBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("gmail_continue_button"),
                            ) {
                                if (busyProvider == AuthProviderChoice.GMAIL_WEB) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Text("$actionPrefix with this Gmail", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3) SIM / Phone Number OTP Sign Up / Log In
                SocialProviderButton(
                    provider = AuthProviderChoice.PHONE,
                    label = if (showSimOtpPanel) "Hide SIM / Phone OTP" else "$actionPrefix with SIM / Phone Number",
                    containerColor = Color(0xFF13261E),
                    contentColor = Color.White,
                    borderColor = EarningsGreenBright.copy(alpha = 0.7f),
                    isLoading = busyProvider == AuthProviderChoice.PHONE,
                    enabled = !isAnyBusy,
                    onClick = {
                        errorMessage = null
                        statusMessage = null
                        showSimOtpPanel = !showSimOtpPanel
                        if (showSimOtpPanel) showGmailInputPanel = false
                    },
                    modifier = Modifier.testTag("sim_phone_toggle_button"),
                )

                if (showSimOtpPanel) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, EarningsGreenBright.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = {
                                    phoneInput = it
                                    errorMessage = null
                                },
                                label = { Text("SIM Phone Number") },
                                placeholder = { Text("+923001234567 or +919876543210") },
                                leadingIcon = {
                                    Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = EarningsGreenBright)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                colors = fieldColors,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sim_phone_input"),
                            )
                            Text(
                                text = "Include country code (+92, +91, +1...) or start with 03xx.",
                                color = YtTextSecondary,
                                fontSize = 11.sp,
                            )

                            val currentVerifId = activeVerificationId
                            if (currentVerifId != null) {
                                OutlinedTextField(
                                    value = otpInput,
                                    onValueChange = {
                                        otpInput = it.filter { ch -> ch.isDigit() }.take(8)
                                        errorMessage = null
                                    },
                                    label = { Text("Enter SMS OTP Code") },
                                    placeholder = { Text("6-digit OTP") },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Lock, contentDescription = null, tint = EarningsGreenBright)
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("sim_otp_input"),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            errorMessage = null
                                            busyProvider = AuthProviderChoice.PHONE
                                            verifyPhoneOtpCode(
                                                verificationId = currentVerifId,
                                                smsCode = otpInput,
                                                scope = scope,
                                                customDisplayName = optionalSignUpName,
                                                customHandle = optionalSignUpHandle,
                                                onAuthSuccess = {
                                                    busyProvider = null
                                                    errorMessage = null
                                                    onAuthSuccess()
                                                },
                                                onAuthError = { msg ->
                                                    busyProvider = null
                                                    errorMessage = msg
                                                },
                                            )
                                        },
                                        enabled = !isAnyBusy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = EarningsGreenBright,
                                            contentColor = Color.Black,
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("sim_verify_otp_button"),
                                    ) {
                                        Text("Verify OTP", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            errorMessage = null
                                            busyProvider = AuthProviderChoice.PHONE
                                            sendPhoneOtpVerification(
                                                context = context,
                                                rawPhoneNumber = phoneInput,
                                                scope = scope,
                                                customDisplayName = optionalSignUpName,
                                                customHandle = optionalSignUpHandle,
                                                resendToken = activeResendToken,
                                                onCodeSent = { verId, token, formatted ->
                                                    busyProvider = null
                                                    activeVerificationId = verId
                                                    activeResendToken = token
                                                    sentPhoneDisplay = formatted
                                                    statusMessage = "OTP resent to $formatted"
                                                },
                                                onAuthSuccess = {
                                                    busyProvider = null
                                                    onAuthSuccess()
                                                },
                                                onAuthError = { msg ->
                                                    busyProvider = null
                                                    errorMessage = msg
                                                },
                                            )
                                        },
                                        enabled = !isAnyBusy,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text("Resend", color = Color.White, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            } else {
                                Button(
                                    onClick = {
                                        errorMessage = null
                                        statusMessage = null
                                        busyProvider = AuthProviderChoice.PHONE
                                        sendPhoneOtpVerification(
                                            context = context,
                                            rawPhoneNumber = phoneInput,
                                            scope = scope,
                                            customDisplayName = optionalSignUpName,
                                            customHandle = optionalSignUpHandle,
                                            onCodeSent = { verId, token, formatted ->
                                                busyProvider = null
                                                activeVerificationId = verId
                                                activeResendToken = token
                                                sentPhoneDisplay = formatted
                                                statusMessage = "OTP sent to $formatted. Enter the code below."
                                            },
                                            onAuthSuccess = {
                                                busyProvider = null
                                                onAuthSuccess()
                                            },
                                            onAuthError = { msg ->
                                                busyProvider = null
                                                errorMessage = msg
                                            },
                                        )
                                    },
                                    enabled = !isAnyBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EarningsGreenBright,
                                        contentColor = Color.Black,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("sim_send_otp_button"),
                                ) {
                                    Text("Send OTP to SIM", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4) TikTok Account Sign Up / Log In
                SocialProviderButton(
                    provider = AuthProviderChoice.TIKTOK,
                    label = "$actionPrefix with TikTok",
                    containerColor = Color(0xFF141821),
                    contentColor = Color.White,
                    borderColor = Color(0xFF00F2EA).copy(alpha = 0.75f),
                    isLoading = busyProvider == AuthProviderChoice.TIKTOK,
                    enabled = !isAnyBusy,
                    onClick = {
                        errorMessage = null
                        statusMessage = null
                        busyProvider = AuthProviderChoice.TIKTOK
                        onOAuthProviderSignInClicked(
                            context = context,
                            provider = AuthProviderChoice.TIKTOK,
                            customDisplayName = optionalSignUpName,
                            customHandle = optionalSignUpHandle,
                            onAuthSuccess = {
                                busyProvider = null
                                errorMessage = null
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                busyProvider = null
                                errorMessage = msg
                                authMode = AuthMode.SIGN_UP
                            },
                            scope = scope,
                            onAuthCancelled = { busyProvider = null },
                        )
                    },
                    modifier = Modifier.testTag("tiktok_sign_in_button"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 5) Facebook Sign Up / Log In
                SocialProviderButton(
                    provider = AuthProviderChoice.FACEBOOK,
                    label = "$actionPrefix with Facebook",
                    containerColor = Color(0xFF1877F2),
                    contentColor = Color.White,
                    borderColor = Color(0xFF1877F2),
                    isLoading = busyProvider == AuthProviderChoice.FACEBOOK,
                    enabled = !isAnyBusy,
                    onClick = {
                        errorMessage = null
                        statusMessage = null
                        busyProvider = AuthProviderChoice.FACEBOOK
                        onOAuthProviderSignInClicked(
                            context = context,
                            provider = AuthProviderChoice.FACEBOOK,
                            customDisplayName = optionalSignUpName,
                            customHandle = optionalSignUpHandle,
                            onAuthSuccess = {
                                busyProvider = null
                                errorMessage = null
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                busyProvider = null
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = { busyProvider = null },
                        )
                    },
                    modifier = Modifier.testTag("facebook_sign_in_button"),
                )

                if (statusMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = Color(0xFF102A1E),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = statusMessage.orEmpty(),
                            color = EarningsGreenBright,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = Color(0xFF331111),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            color = Color(0xFFFF8A80),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}
