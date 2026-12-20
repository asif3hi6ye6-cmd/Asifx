package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit

enum class AuthProviderChoice(val providerId: String, val displayName: String) {
    GOOGLE("google.com", "Gmail / Google"),
    GMAIL_WEB("google.com", "Gmail"),
    PHONE("phone", "SIM / Phone"),
    TIKTOK("oidc.tiktok", "TikTok"),
    FACEBOOK("facebook.com", "Facebook"),
}

object PendingProfileDraftStore {
    @Volatile
    var displayName: String? = null
    @Volatile
    var handle: String? = null

    fun setDraft(name: String?, handleInput: String?) {
        displayName = name?.trim()?.take(80)?.ifBlank { null }
        val cleanHandle = handleInput?.trim()?.removePrefix("@")
            ?.replace(Regex("[^a-zA-Z0-9_.]"), "")
            ?.take(24)
            ?.ifBlank { null }
        handle = cleanHandle?.let { "@$it" }
    }

    fun consumeDraft(): Pair<String?, String?> {
        val pair = displayName to handle
        displayName = null
        handle = null
        return pair
    }
}

internal fun normalizePhoneNumberForOtp(rawInput: String): String? {
    val compact = rawInput.trim().replace(Regex("[\\s\\-()]+"), "")
    if (compact.isBlank()) return null
    val normalized = when {
        compact.startsWith("+") -> "+" + compact.drop(1).filter { it.isDigit() }
        compact.startsWith("00") -> "+" + compact.drop(2).filter { it.isDigit() }
        compact.startsWith("03") && compact.length == 11 && compact.all { it.isDigit() } ->
            "+92" + compact.drop(1)
        compact.length in 10..15 && compact.all { it.isDigit() } -> "+$compact"
        else -> return null
    }
    val digitsCount = normalized.drop(1).length
    return if (normalized.startsWith("+") && digitsCount in 8..15) normalized else null
}

internal fun isValidGmailOrEmailInput(rawEmail: String): Boolean {
    val clean = rawEmail.trim()
    if (clean.length !in 5..120) return false
    return '@' in clean && '.' in clean.substringAfter('@') && !clean.contains(' ')
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val result = credentialManager.getCredential(context, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

suspend fun verifyActiveSessionOrClear(credentialManager: CredentialManager): FirebaseUser? {
    val user = Firebase.auth.currentUser ?: return null
    return try {
        withTimeoutOrNull(2000L) {
            user.reload().await()
        }
        Firebase.auth.currentUser ?: user
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthException) {
        val code = e.errorCode
        if (
            code == "ERROR_USER_NOT_FOUND" ||
            code == "ERROR_USER_DISABLED" ||
            code == "ERROR_USER_TOKEN_EXPIRED" ||
            code == "ERROR_INVALID_USER_TOKEN"
        ) {
            Log.w("Auth", "Clearing stale/invalid Firebase session ($code)")
            withContext(NonCancellable) {
                runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
                Firebase.auth.signOut()
            }
            null
        } else {
            user
        }
    } catch (_: Exception) {
        user
    }
}

private suspend fun applyOptionalDisplayName(
    customDisplayName: String?,
    customHandle: String? = null,
) {
    val cleanName = customDisplayName?.trim()?.take(80).orEmpty()
    PendingProfileDraftStore.setDraft(cleanName.ifBlank { null }, customHandle)
    val user = Firebase.auth.currentUser ?: return
    if (cleanName.isNotBlank() && user.displayName.isNullOrBlank()) {
        runCatching {
            val update = userProfileChangeRequest { displayName = cleanName }
            user.updateProfile(update).await()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    customDisplayName: String? = null,
    customHandle: String? = null,
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activityContext = context.findActivity()
            if (activityContext == null) {
                onAuthError("Unable to open sign-in sheet from non-Activity context")
                return@launch
            }
            val result = credentialManager.getCredential(activityContext, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                applyOptionalDisplayName(customDisplayName, customHandle)
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No device Google credentials found; falling back to Gmail browser OAuth", e)
            onOAuthProviderSignInClicked(
                context = context,
                provider = AuthProviderChoice.GMAIL_WEB,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
                scope = scope,
                onAuthCancelled = onAuthCancelled,
                customDisplayName = customDisplayName,
                customHandle = customHandle,
            )
        } catch (e: androidx.credentials.exceptions.GetCredentialException) {
            Log.w("Auth", "Credential Manager unavailable (${e.javaClass.simpleName}); opening fresh Gmail chooser", e)
            onOAuthProviderSignInClicked(
                context = context,
                provider = AuthProviderChoice.GMAIL_WEB,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
                scope = scope,
                onAuthCancelled = onAuthCancelled,
                customDisplayName = customDisplayName,
                customHandle = customHandle,
            )
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(mapAuthErrorMessage(AuthProviderChoice.GOOGLE, e))
        }
    }
}

fun onOAuthProviderSignInClicked(
    context: Context,
    provider: AuthProviderChoice,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    customDisplayName: String? = null,
    customHandle: String? = null,
    loginHintEmail: String? = null,
) {
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to start ${provider.displayName} login from this screen.")
        return
    }
    scope.launch {
        try {
            val pending = Firebase.auth.pendingAuthResult
            if (pending != null) {
                pending.await()
                applyOptionalDisplayName(customDisplayName, customHandle)
                onAuthSuccess()
                return@launch
            }
            val builder = OAuthProvider.newBuilder(provider.providerId)
            when (provider) {
                AuthProviderChoice.FACEBOOK -> {
                    builder.scopes = listOf("public_profile", "email")
                }
                AuthProviderChoice.GOOGLE, AuthProviderChoice.GMAIL_WEB -> {
                    builder.scopes = listOf("email", "profile")
                    val cleanEmail = loginHintEmail?.trim()?.takeIf { it.isNotBlank() }
                    if (cleanEmail != null) {
                        builder.addCustomParameter("login_hint", cleanEmail)
                    } else {
                        builder.addCustomParameter("prompt", "select_account")
                    }
                }
                AuthProviderChoice.TIKTOK -> {
                    builder.scopes = listOf("user.info.basic")
                }
                AuthProviderChoice.PHONE -> Unit
            }
            Firebase.auth.startActivityForSignInWithProvider(activity, builder.build()).await()
            applyOptionalDisplayName(customDisplayName, customHandle)
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            if (e.errorCode == "ERROR_WEB_CONTEXT_CANCELED") {
                Log.w("Auth", "${provider.displayName} flow cancelled", e)
                onAuthCancelled()
            } else {
                Log.e("Auth", "${provider.displayName} sign-in error (${e.errorCode})", e)
                onAuthError(mapAuthErrorMessage(provider, e))
            }
        } catch (e: Exception) {
            Log.e("Auth", "${provider.displayName} sign-in failed", e)
            onAuthError(mapAuthErrorMessage(provider, e))
        }
    }
}

fun sendPhoneOtpVerification(
    context: Context,
    rawPhoneNumber: String,
    scope: CoroutineScope,
    customDisplayName: String? = null,
    customHandle: String? = null,
    resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken, formattedPhone: String) -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
) {
    val activity = context as? Activity
    if (activity == null) {
        onAuthError("Unable to start SIM verification from this screen.")
        return
    }
    val formattedPhone = normalizePhoneNumberForOtp(rawPhoneNumber)
    if (formattedPhone == null) {
        onAuthError("Enter a valid SIM phone number with country code (e.g. +923001234567 or +919876543210).")
        return
    }

    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            scope.launch {
                try {
                    Firebase.auth.signInWithCredential(credential).await()
                    applyOptionalDisplayName(customDisplayName, customHandle)
                    onAuthSuccess()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onAuthError(mapAuthErrorMessage(AuthProviderChoice.PHONE, e))
                }
            }
        }

        override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
            Log.e("Auth", "SIM Phone verification failed", e)
            val msg = when (e) {
                is FirebaseTooManyRequestsException ->
                    "Too many OTP attempts from this device. Please wait a little or sign up with Gmail / Google."
                else -> mapAuthErrorMessage(AuthProviderChoice.PHONE, e)
            }
            onAuthError(msg)
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken,
        ) {
            onCodeSent(verificationId, token, formattedPhone)
        }
    }

    val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
        .setPhoneNumber(formattedPhone)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setActivity(activity)
        .setCallbacks(callbacks)
    if (resendToken != null) {
        builder.setForceResendingToken(resendToken)
    }
    PhoneAuthProvider.verifyPhoneNumber(builder.build())
}

fun verifyPhoneOtpCode(
    verificationId: String,
    smsCode: String,
    scope: CoroutineScope,
    customDisplayName: String? = null,
    customHandle: String? = null,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
) {
    val cleanCode = smsCode.trim()
    if (cleanCode.length < 4 || !cleanCode.all { it.isDigit() }) {
        onAuthError("Enter the 6-digit OTP code sent to your SIM.")
        return
    }
    scope.launch {
        try {
            val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
            Firebase.auth.signInWithCredential(credential).await()
            applyOptionalDisplayName(customDisplayName, customHandle)
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "SIM OTP verification failed", e)
            onAuthError(mapAuthErrorMessage(AuthProviderChoice.PHONE, e))
        }
    }
}

suspend fun resolvePendingOAuthIfPresent(
    customDisplayName: String? = null,
    customHandle: String? = null,
): Boolean {
    val pending = Firebase.auth.pendingAuthResult ?: return false
    return try {
        pending.await()
        applyOptionalDisplayName(customDisplayName, customHandle)
        true
    } catch (_: Exception) {
        false
    }
}

private fun mapAuthErrorMessage(provider: AuthProviderChoice, error: Exception): String {
    if (error is FirebaseAuthException) {
        return when (error.errorCode) {
            "ERROR_OPERATION_NOT_ALLOWED" -> when (provider) {
                AuthProviderChoice.PHONE ->
                    "SIM / Phone OTP is not enabled in Firebase Authentication yet. Enable Phone sign-in in Firebase Console, or sign up with Gmail / Google."
                AuthProviderChoice.TIKTOK ->
                    "TikTok OAuth requires oidc.tiktok in Firebase Console. Enter your @tiktok username above and tap Gmail / Google or SIM to create your account right now."
                else ->
                    "${provider.displayName} is not enabled in Firebase Authentication yet. Enable ${provider.displayName} in Firebase Console or use Gmail / Google."
            }
            "ERROR_INVALID_PHONE_NUMBER" ->
                "Invalid phone number format. Include country code (e.g. +923001234567 or +919876543210)."
            "ERROR_INVALID_VERIFICATION_CODE" ->
                "Incorrect OTP code. Check the SMS sent to your SIM and try again."
            "ERROR_SESSION_EXPIRED" ->
                "OTP expired. Tap Resend OTP to get a fresh SMS code."
            "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                "An account with this email already exists under another provider (such as Gmail / Google). Please log in with that provider."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "No Internet connection while connecting to ${provider.displayName}. Turn on your data or Wi-Fi and try again."
            "ERROR_WEB_CONTEXT_ALREADY_PRESENTED" ->
                "Sign-in window is already open. Complete or close it first."
            else -> error.localizedMessage ?: "${provider.displayName} sign-in failed."
        }
    }
    return error.localizedMessage ?: "${provider.displayName} sign-in failed."
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun GoogleBrandLogo(size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val strokeW = this.size.minDimension * 0.21f
        val pad = strokeW / 2f
        val arcSize = Size(this.size.width - strokeW, this.size.height - strokeW)
        val topLeft = Offset(pad, pad)
        // Blue right-side arc
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -15f,
            sweepAngle = 58f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt),
        )
        // Green bottom arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 43f,
            sweepAngle = 92f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt),
        )
        // Yellow left arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt),
        )
        // Red top arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 225f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Butt),
        )
        // Blue horizontal crossbar
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(this.size.width * 0.50f, this.size.height * 0.50f),
            end = Offset(this.size.width - pad * 0.45f, this.size.height * 0.50f),
            strokeWidth = strokeW,
            cap = StrokeCap.Butt,
        )
    }
}

@Composable
fun GmailBrandLogo(size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = h * 0.16f
        val left = w * 0.10f
        val right = w * 0.90f
        val top = h * 0.22f
        val bottom = h * 0.78f
        val midX = w * 0.50f
        val midY = h * 0.55f
        // Left vertical pillar (Blue)
        drawLine(Color(0xFF4285F4), Offset(left, bottom), Offset(left, top), strokeW, StrokeCap.Round)
        // Right vertical pillar (Green)
        drawLine(Color(0xFF34A853), Offset(right, bottom), Offset(right, top), strokeW, StrokeCap.Round)
        // Top V (Red)
        val mPath = Path().apply {
            moveTo(left, top)
            lineTo(midX, midY)
            lineTo(right, top)
        }
        drawPath(mPath, Color(0xFFEA4335), style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Right upper flap accent (Yellow)
        drawLine(Color(0xFFFBBC05), Offset(right, top), Offset(right * 0.74f, top + (midY - top) * 0.65f), strokeW * 0.95f, StrokeCap.Round)
    }
}

@Composable
fun GoogleSignInButton(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
    buttonLabel: String? = null,
    customDisplayName: String? = null,
    customHandle: String? = null,
    enabled: Boolean = true,
    isBusyExternally: Boolean = false,
    onLoadingChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    // Safety reset so the Gmail/Google button never remains permanently stuck if the system sheet loses focus.
    LaunchedEffect(isLoading) {
        if (isLoading) {
            kotlinx.coroutines.delay(12_000L)
            isLoading = false
            onLoadingChanged(false)
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && isLoading) {
                isLoading = false
                onLoadingChanged(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Button(
        onClick = {
            if (isLoading) return@Button
            isLoading = true
            onLoadingChanged(true)
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isLoading = false
                    onLoadingChanged(false)
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onLoadingChanged(false)
                    onAuthError(msg)
                },
                scope = scope,
                onAuthCancelled = {
                    isLoading = false
                    onLoadingChanged(false)
                },
                customDisplayName = customDisplayName,
                customHandle = customHandle,
            )
        },
        enabled = enabled && !isLoading && !isBusyExternally,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, Color(0xFFDADCE0)),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp, pressedElevation = 1.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color(0xFF1F1F1F),
            disabledContainerColor = Color.White.copy(alpha = 0.72f),
            disabledContentColor = Color(0xFF5F6368),
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("google_sign_in_button"),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = Color(0xFF4285F4),
                strokeWidth = 2.5.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Opening Gmail...",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1F1F1F),
            )
        } else {
            GoogleBrandLogo(size = 22.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = buttonLabel ?: context.getString(R.string.sign_in_google),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1F1F1F),
            )
        }
    }
}

@Composable
fun SocialProviderButton(
    provider: AuthProviderChoice,
    label: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    isLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon: ImageVector = when (provider) {
        AuthProviderChoice.FACEBOOK -> Icons.Filled.Public
        AuthProviderChoice.GOOGLE -> Icons.Filled.AccountCircle
        AuthProviderChoice.GMAIL_WEB -> Icons.Filled.Email
        AuthProviderChoice.PHONE -> Icons.Filled.PhoneAndroid
        AuthProviderChoice.TIKTOK -> Icons.Filled.MusicNote
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = contentColor,
                strokeWidth = 2.dp,
            )
        } else {
            if (provider == AuthProviderChoice.GMAIL_WEB) {
                GmailBrandLogo(size = 20.dp)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
