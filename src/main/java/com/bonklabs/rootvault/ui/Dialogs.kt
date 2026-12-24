package com.bonklabs.rootvault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bonklabs.rootvault.RebootInfo
import com.bonklabs.rootvault.RestoreHelp
import com.bonklabs.rootvault.SavedSecret
import com.bonklabs.rootvault.UiError
import com.bonklabs.rootvault.VaultRequest
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun BusyDialog(message: String, progress: Float?) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp).fillMaxWidth()) {
                Text(message, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(16.dp))
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = VaultOrange,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${(progress.coerceIn(0f, 1f) * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = VaultOrange, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ConfirmVaultDialog(req: VaultRequest, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Vault & clean device?") },
        text = { Text("This will remove ${req.fileCount} files totaling ${formatSize(req.bytes)}. Your device will reboot. Continue?") },
        confirmButton = {
            Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun SetPasswordDialog(saved: SavedSecret?, onSubmit: (CharArray, String) -> Unit, onDismiss: () -> Unit) {
    var isPin by remember { mutableStateOf(saved?.type == "pin") }
    var pw by remember { mutableStateOf(saved?.value ?: "") }
    var pw2 by remember { mutableStateOf(saved?.value ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val kind = if (isPin) "PIN" else "password"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Set vault PIN or password") },
        text = {
            Column {
                Text(
                    "This $kind encrypts the vault with AES-256. RootVault remembers it on this device so Restore can use it again. If you uninstall RootVault, it cannot be recovered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isPin,
                        onClick = { isPin = true; pw = ""; pw2 = ""; error = null },
                        label = { Text("PIN") }
                    )
                    FilterChip(
                        selected = !isPin,
                        onClick = { isPin = false; pw = ""; pw2 = ""; error = null },
                        label = { Text("Password") }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pw,
                    onValueChange = { input ->
                        pw = if (isPin) input.filter { it.isDigit() }.take(8) else input
                        error = null
                    },
                    label = { Text(if (isPin) "PIN (4 to 8 digits)" else "Password") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pw2,
                    onValueChange = { input ->
                        pw2 = if (isPin) input.filter { it.isDigit() }.take(8) else input
                        error = null
                    },
                    label = { Text(if (isPin) "Confirm PIN" else "Confirm password") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (saved != null && pw == saved.value && pw2 == saved.value) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Your saved ${if (saved.type == "pin") "PIN" else "password"} is filled in. Edit it to use a new one.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        isPin && (pw.length < 4 || pw.length > 8) -> error = "Use a PIN with 4 to 8 digits."
                        !isPin && pw.length < 4 -> error = "Use at least 4 characters."
                        pw != pw2 -> error = if (isPin) "PINs do not match." else "Passwords do not match."
                        else -> onSubmit(pw.toCharArray(), if (isPin) "pin" else "password")
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)
            ) { Text("Choose save location") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EnterPasswordDialog(
    title: String,
    subtitle: String,
    initial: String = "",
    initialType: String = "password",
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit
) {
    var isPin by remember { mutableStateOf(initialType == "pin") }
    var pw by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val kind = if (isPin) "PIN" else "password"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = {
            Column {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isPin,
                        onClick = { isPin = true; error = null },
                        label = { Text("PIN") }
                    )
                    FilterChip(
                        selected = !isPin,
                        onClick = { isPin = false; error = null },
                        label = { Text("Password") }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pw,
                    onValueChange = { input ->
                        pw = if (isPin) input.filter { it.isDigit() }.take(8) else input
                        error = null
                    },
                    label = { Text(kind) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Your saved ${if (initialType == "pin") "PIN" else "password"} is filled in. Tap Continue, or edit it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pw.isEmpty() -> error = "Enter the vault $kind."
                        isPin && pw.length < 4 -> error = "A PIN has 4 to 8 digits."
                        else -> onSubmit(pw.toCharArray())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = VaultGreen, contentColor = VaultOnGreen)
            ) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun OverwriteDialog(existing: List<String>, onContinue: () -> Unit, onCancel: () -> Unit) {
    val shown = existing.take(8).joinToString("\n") { "• $it" } + if (existing.size > 8) "\n… and ${existing.size - 8} more" else ""
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Overwrite existing files?") },
        text = { Text("These paths already exist on your device:\n\n$shown\n\nOverwrite them with the vault contents?") },
        confirmButton = {
            Button(onClick = onContinue, colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)) { Text("Overwrite") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
    )
}

@Composable
fun ErrorDialog(err: UiError, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(err.title) },
        text = { Text(err.message) },
        confirmButton = { Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)) { Text("OK") } }
    )
}

@Composable
fun ResumeDialog(startedAt: Long, onResume: () -> Unit, onDismiss: () -> Unit) {
    val whenText = if (startedAt > 0) " (started ${formatDate(startedAt)})" else ""
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Restore was interrupted") },
        text = { Text("The last restore did not finish$whenText. Do you want to resume it?") },
        confirmButton = {
            Button(onClick = onResume, colors = ButtonDefaults.buttonColors(containerColor = VaultGreen, contentColor = VaultOnGreen)) { Text("Resume restore") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Dismiss") } }
    )
}

@Composable
fun RestoreHelpDialog(help: RestoreHelp, onInstall: (File) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Root is needed to restore") },
        text = {
            Column {
                Text(
                    "Your root apps were removed when you vaulted. Restore needs root access. RootVault saved copies of your root apps inside the vault. Install them, run your root app to get root back, grant RootVault superuser access, then tap Restore again with the same vault file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (help.apks.isEmpty()) {
                    Text(
                        "This vault has no saved root apps. Install your root app manually, get root, then tap Restore again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text("Saved root apps:", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    for (a in help.apks) {
                        Button(
                            onClick = { onInstall(a.file) },
                            colors = ButtonDefaults.buttonColors(containerColor = VaultGreen, contentColor = VaultOnGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Install ${a.label}") }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun RebootCountdownDialog(info: RebootInfo, onFinished: () -> Unit) {
    var count by remember { mutableIntStateOf(5) }
    var fired by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (count > 0) {
            delay(1000)
            count -= 1
        }
        if (!fired) {
            fired = true
            onFinished()
        }
    }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(info.title, fontWeight = FontWeight.Bold) },
        text = { Text(info.message + "\n\nDevice will reboot in $count…") },
        confirmButton = {
            TextButton(onClick = { if (!fired) { fired = true; onFinished() } }) { Text("Reboot now") }
        }
    )
}
