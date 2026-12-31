package ph.jiln.attendance.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import ph.jiln.attendance.data.PinVerifier
import ph.jiln.attendance.data.RecoveryCode

/** Walks the ContextWrapper chain to the hosting Activity. */
fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Keeps a screen out of screenshots and the recent-apps thumbnail while
 * [enabled] (Settings → Security & privacy → Block screenshots). Pure side
 * effect: sets FLAG_SECURE on the window and clears it when the screen leaves.
 */
@Composable
fun SecureScreen(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled) {
        val window = view.context.findActivity()?.window
        if (enabled && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (enabled && window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

/**
 * Full-screen unlock overlay shown on cold start and after the configured
 * idle timeout (1.7). Recovery is never a dead end: the app PIN, the phone's
 * own screen lock (fingerprint / pattern / PIN via BiometricPrompt) and the
 * one-time recovery code all unlock it.
 */
@Composable
fun LockScreen(viewModel: AppViewModel) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var recoveryMode by remember { mutableStateOf(false) }
    var recoveryText by remember { mutableStateOf("") }

    // Android 11+ can show the strong biometric (fingerprint) together with
    // the phone's own PIN / pattern / password in one prompt; older versions
    // pair a weaker biometric with the device credential the same way.
    val authenticators = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    }
    // From Android 11 a phone with a screen lock can be prompted with the
    // device credential alone, even when no strong biometric is enrolled.
    val credentialOnly = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && runCatching {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
    }
    val biometricReady = remember(context) {
        runCatching {
            BiometricManager.from(context).canAuthenticate(authenticators) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
    }
    val deviceSecure = remember(context) {
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true
    }

    // API 26–29 fallback: the system "confirm your screen lock" screen.
    val credentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.markUnlocked()
        } else {
            error = "Screen lock was cancelled."
        }
    }

    fun submitPin() {
        if (busy) return
        if (!PinVerifier.isAcceptable(pin)) {
            error = "Enter your 4–8 digit PIN."
            return
        }
        busy = true
        viewModel.unlockWithPin(pin) { ok ->
            busy = false
            if (ok) {
                pin = ""
                error = null
            } else {
                error = "That PIN is not correct. Try again."
            }
        }
    }

    fun submitRecovery() {
        if (busy) return
        val code = RecoveryCode.normalize(recoveryText)
        if (code.isEmpty()) {
            error = "Enter the recovery code you saved."
            return
        }
        busy = true
        viewModel.unlockWithRecoveryCode(recoveryText) { ok ->
            busy = false
            if (ok) {
                recoveryText = ""
                recoveryMode = false
                error = null
            } else {
                error = "That recovery code is not correct."
            }
        }
    }

    fun launchDeviceLock() {
        val activity = context.findActivity()
        val fragmentActivity = activity as? FragmentActivity
        if (fragmentActivity == null) {
            error = "Use your PIN to unlock."
            return
        }
        // One system prompt: fingerprint when the phone has it, with the
        // phone's PIN / pattern / password as the always-available backup.
        // Android 11+ can also show the device credential on its own.
        val promptAuthenticators = when {
            biometricReady -> authenticators
            credentialOnly -> BiometricManager.Authenticators.DEVICE_CREDENTIAL
            else -> null
        }
        if (promptAuthenticators != null) {
            val credentialOnlyPrompt =
                promptAuthenticators == BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val prompt = BiometricPrompt(
                fragmentActivity,
                ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        error = null
                        viewModel.markUnlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != BiometricPrompt.ERROR_CANCELED
                        ) {
                            error = errString.toString()
                        }
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock JILN Attendance")
                .setSubtitle(
                    if (credentialOnlyPrompt) "Confirm your phone screen lock"
                    else "Use your fingerprint or phone screen lock"
                )
                .setAllowedAuthenticators(promptAuthenticators)
                .build()
            runCatching { prompt.authenticate(info) }
                .onFailure { error = "Screen lock is not available. Use your PIN." }
        } else if (deviceSecure) {
            // Android 10 and older without a usable biometric: the system
            // "confirm your screen lock" screen.
            val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            @Suppress("DEPRECATION")
            val intent = keyguard?.createConfirmDeviceCredentialIntent(
                "Unlock JILN Attendance",
                "Confirm your phone screen lock"
            )
            if (intent != null) {
                credentialLauncher.launch(intent)
            } else {
                error = "Screen lock is not available. Use your PIN."
            }
        } else {
            error = "No screen lock is set on this phone. Use your PIN."
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "JILN Attendance is locked",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (recoveryMode) "Enter the one-time recovery code you saved when you turned on the app lock."
                else "Enter your PIN to continue.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))

            if (!recoveryMode) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        if (value.length <= PinVerifier.MAX_LENGTH && value.all { it.isDigit() }) {
                            pin = value
                            error = null
                        }
                    },
                    label = { Text("PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { submitPin() },
                    enabled = pin.isNotEmpty() && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) "Checking…" else "Unlock", fontWeight = FontWeight.Bold)
                }
                if (biometricReady || credentialOnly || deviceSecure) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { launchDeviceLock() },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.height(0.dp))
                        Text("  Use fingerprint or phone screen lock")
                    }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = {
                    recoveryMode = true
                    error = null
                }) {
                    Text("Use recovery code instead")
                }
            } else {
                OutlinedTextField(
                    value = recoveryText,
                    onValueChange = { value ->
                        recoveryText = value.take(20)
                        error = null
                    },
                    label = { Text("Recovery code") },
                    placeholder = { Text("XXXX-XXXX-XXXX") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { submitRecovery() },
                    enabled = recoveryText.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) "Checking…" else "Unlock with code", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = {
                    recoveryMode = false
                    error = null
                }) {
                    Text("Back to PIN")
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "There is no lockout. If you forget your PIN, use the recovery code or your phone's screen lock.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
