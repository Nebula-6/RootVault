package com.bonklabs.rootvault.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private const val DISCORD_HANDLE = "@bonklabs"
private const val GITHUB_URL = "https://github.com/Nebula-6/RootVault"

@Composable
fun WelcomeScreen(onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(top = 12.dp)
        ) {
            Text("RootVault", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colors.onBackground)
            Text("Archive. Clean. Restore. One tap.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))

            TourCard(
                title = "1. Check what is tracked",
                body = "The main screen shows ROOTED via [app] when a root app is detected, or CLEAN when none is found. It lists the files and folders RootVault will vault. Tap Manage to add or remove paths, browse the device with root, and add custom root apps."
            )
            Spacer(Modifier.height(10.dp))
            TourCard(
                title = "2. Vault & Clean",
                body = "Tap the orange button. Choose a PIN (4 to 8 digits) or a password, then pick a save location such as Download. RootVault packs your tracked files and your root app installers into one AES-256 encrypted .zip, deletes the originals, removes root apps, disables root, and reboots."
            )
            Spacer(Modifier.height(10.dp))
            TourCard(
                title = "3. Restore & Reboot",
                body = "After the reboot, open RootVault and tap the green button. Pick your vault .zip and enter the PIN or password. RootVault puts the files back with correct permissions, installs the saved root apps, deletes the old vault file, and reboots."
            )
            Spacer(Modifier.height(10.dp))
            TourCard(
                title = "Important",
                body = "RootVault does not re-root your device. After Restore, run your root app (Tiramisu, Singularity, or Root Beer) to get root back. Keep your vault file safe. RootVault remembers your PIN or password on this device, but it cannot be recovered if you uninstall the app."
            )
            Spacer(Modifier.height(10.dp))
            TourCard(
                title = "Compatibility",
                body = "Made for the Meta Quest rooting community. Compatible with Tiramisu, Singularity, and Root Beer (Lantern)."
            )
            Spacer(Modifier.height(14.dp))

            Surface(color = colors.surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Creator", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Discord: $DISCORD_HANDLE  (tap to copy)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultOrangeSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                clipboard.setText(AnnotatedString(DISCORD_HANDLE))
                                Toast.makeText(context, "Copied $DISCORD_HANDLE", Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        GITHUB_URL,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultOrangeSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                                } catch (_: Throwable) {
                                    Toast.makeText(context, GITHUB_URL, Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Made by @bonklabs with AI help.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)
        ) {
            Text("Get started", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "You can open this tour again with the info button on the main screen.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TourCard(title: String, body: String) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
