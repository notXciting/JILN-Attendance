package ph.jiln.attendance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.LockTimeout
import ph.jiln.attendance.data.PinVerifier

/**
 * Sets or changes the app-lock PIN. On success the caller shows the fresh
 * one-time recovery code once (see [RecoveryCodeDialog]); only salted hashes
 * are stored.
 */
@Composable
fun AppLockSetupDialog(
    viewModel: AppViewModel,
    isChange: Boolean,
    initialTimeout: LockTimeout,
    onDismiss: () -> Unit,
    onEnabled: (recoveryCode: String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var timeout by remember { mutableStateOf(initialTimeout) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        if (busy) return
        if (!PinVerifier.isAcceptable(pin)) {
            error = "Use 4–8 digits."
            return
        }
        if (pin != confirm) {
            error = "The two PINs do not match."
            return
        }
        busy = true
        val done: (String?) -> Unit = { code ->
            busy = false
            if (code != null) onEnabled(code) else error = "Could not save the PIN. Try again."
        }
        if (isChange) viewModel.changeAppLockPin(pin, done)
        else viewModel.enableAppLock(pin, timeout, done)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isChange) "Change app lock PIN" else "Turn on app lock",
                color = MaterialTheme.colorScheme.primary
            )
        },
        text = {
            Column {
                Text(
                    if (isChange)
                        "Choose a new 4–8 digit PIN. A new one-time recovery code is issued as well."
                    else
                        "Choose a 4–8 digit PIN. You can also unlock with your phone's own screen lock and a one-time recovery code shown next."
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        if (value.length <= PinVerifier.MAX_LENGTH && value.all { it.isDigit() }) {
                            pin = value
                            error = null
                        }
                    },
                    label = { Text("New PIN (4–8 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { value ->
                        if (value.length <= PinVerifier.MAX_LENGTH && value.all { it.isDigit() }) {
                            confirm = value
                            error = null
                        }
                    },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isChange) {
                    Spacer(Modifier.height(10.dp))
                    SectionLabel("Ask for the PIN")
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (option in LockTimeout.entries) {
                            RowChip(
                                label = option.label,
                                selected = timeout == option,
                                onClick = { timeout = option }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = !busy) {
                Text(if (busy) "Saving…" else "Save PIN", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** A small single-select chip row used inside dialogs. */
@Composable
private fun RowChip(label: String, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(JilnTokens.PillPercent)
    )
}

/**
 * Confirms the current PIN before turning the app lock off. Turning the lock
 * off forgets the PIN and the recovery code.
 */
@Composable
fun AppLockDisableDialog(
    viewModel: AppViewModel,
    onDismiss: () -> Unit,
    onDisabled: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        if (busy) return
        if (!PinVerifier.isAcceptable(pin)) {
            error = "Enter your 4–8 digit PIN."
            return
        }
        busy = true
        // Reuse the PIN verifier: the app is already unlocked at this point,
        // so a match only confirms it is the owner turning the lock off.
        viewModel.unlockWithPin(pin) { ok ->
            busy = false
            if (ok) onDisabled() else error = "That PIN is not correct."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Turn off app lock?", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column {
                Text("Enter your PIN to confirm. Turning the lock off forgets the PIN and the recovery code.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        if (value.length <= PinVerifier.MAX_LENGTH && value.all { it.isDigit() }) {
                            pin = value
                            error = null
                        }
                    },
                    label = { Text("Current PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = !busy) {
                Text(if (busy) "Checking…" else "Turn off lock", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Shows the one-time recovery code exactly once. The dialog can only be
 * dismissed once the user confirms they saved it; the code itself is stored
 * only as a salted hash from then on.
 */
@Composable
fun RecoveryCodeDialog(
    code: String,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { /* must confirm with the button */ },
        title = { Text("Save your recovery code", color = MaterialTheme.colorScheme.primary) },
        text = {
            Column {
                Text(
                    "This code is shown once. Write it down and keep it somewhere safe — it is the way back in if you forget your PIN."
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    code,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                }) {
                    Text(if (copied) "Copied to clipboard" else "Copy code")
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { saved = true }) {
                    Text(if (saved) "I saved the code ✓" else "I saved the code", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = saved) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}
