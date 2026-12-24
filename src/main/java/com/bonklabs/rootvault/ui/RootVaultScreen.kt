package com.bonklabs.rootvault.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bonklabs.rootvault.PathInfo
import com.bonklabs.rootvault.TrackedItem
import com.bonklabs.rootvault.VaultViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RootVaultApp(vm: VaultViewModel) {
    val context = LocalContext.current
    var showManage by remember { mutableStateOf(false) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        vm.onVaultUri(uri)
    }
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            vm.onRestoreUri(uri)
        }
    }

    LaunchedEffect(vm.vaultDocRequest) {
        if (vm.vaultDocRequest > 0) {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
            createDoc.launch("RootVault-$stamp.zip")
        }
    }
    LaunchedEffect(vm.restoreDocRequest) {
        if (vm.restoreDocRequest > 0) openDoc.launch(arrayOf("*/*"))
    }
    LaunchedEffect(vm.toastText) {
        val t = vm.toastText
        if (t != null) {
            Toast.makeText(context, t, Toast.LENGTH_LONG).show()
            vm.toastText = null
        }
    }
    LaunchedEffect(vm.launchInstall) {
        val f = vm.launchInstall
        if (f != null) {
            vm.launchInstall = null
            try {
                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
                val i = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
            } catch (e: Exception) {
                vm.toastText = "Could not open the installer: ${e.message}"
            }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refreshRoot()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    BackHandler(enabled = showManage || vm.showWelcome) {
        if (showManage) showManage = false else vm.finishWelcome()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (showManage) ManageScreen(vm, onBack = { showManage = false })
        else if (vm.showWelcome) WelcomeScreen(onClose = { vm.finishWelcome() })
        else MainScreen(vm, onManage = { showManage = true }, onWelcome = { vm.openWelcome() })
    }

    vm.vaultRequest?.let { req ->
        ConfirmVaultDialog(req, onConfirm = { vm.confirmVaultRequest() }, onDismiss = { vm.cancelVaultRequest() })
    }
    if (vm.showCreatePassword) {
        SetPasswordDialog(
            saved = vm.savedSecret,
            onSubmit = { pw, type -> vm.submitVaultPassword(pw, type) },
            onDismiss = { vm.cancelVaultPassword() }
        )
    }
    if (vm.showRestorePassword) {
        val sec = vm.savedSecret
        val savedType = sec?.type ?: "password"
        EnterPasswordDialog(
            title = "Enter vault PIN or password",
            subtitle = "Enter the PIN or password that protects this vault.",
            initial = sec?.value ?: "",
            initialType = savedType,
            onSubmit = { vm.submitRestorePassword(it) },
            onDismiss = { vm.showRestorePassword = false }
        )
    }
    vm.overwriteState?.let { ow ->
        OverwriteDialog(ow.existing, onContinue = { vm.confirmOverwrite() }, onCancel = { vm.cancelOverwrite() })
    }
    vm.restoreHelp?.let { help ->
        RestoreHelpDialog(help, onInstall = { vm.installApk(it) }, onDismiss = { vm.dismissRestoreHelp() })
    }
    vm.error?.let { err ->
        ErrorDialog(err, onDismiss = { vm.error = null })
    }
    vm.rebootInfo?.let { info ->
        RebootCountdownDialog(info, onFinished = { vm.rebootNow() })
    }
    if (vm.showResumePrompt) {
        ResumeDialog(
            startedAt = vm.pendingRestore?.startedAt ?: 0L,
            onResume = { vm.resumeRestore() },
            onDismiss = { vm.dismissResume() }
        )
    }
    if ((!vm.setupDone && vm.suGranted == true) || vm.showSetup) {
        SetupDialog(vm, onClose = { vm.showSetup = false })
    }
    vm.busy?.let { msg -> BusyDialog(msg, vm.progress) }
}

@Composable
private fun MainScreen(vm: VaultViewModel, onManage: () -> Unit, onWelcome: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("RootVault", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text("Archive. Clean. Restore. One tap.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            IconButton(onClick = onWelcome) {
                Icon(Icons.Default.Info, contentDescription = "Tour", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            TextButton(onClick = onManage) {
                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Manage")
            }
        }
        Spacer(Modifier.height(10.dp))
        StatusBanner(vm)
        Spacer(Modifier.height(10.dp))
        when {
            vm.suGranted == false -> WarningBanner("Root access required. Open your root app and grant RootVault superuser access.") {
                TextButton(onClick = { vm.refreshRoot() }) { Text("Retry") }
            }
            vm.suGranted == null -> WarningBanner("Checking root access…")
            vm.noRootAppWarning -> WarningBanner("No known root app detected. You can still vault custom modules/files.")
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Tracked files & folders",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (vm.suGranted == true) {
                IconButton(onClick = { vm.refreshPathInfos() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (vm.tracked.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No tracked paths yet.\nTap Manage to add files or folders.",
                    textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(vm.tracked, key = { it.path }) { item ->
                    TrackedRow(item, vm.pathInfos[item.path], onToggle = { vm.setTrackedEnabled(item.path, it) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { vm.requestVault() },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)
        ) {
            Icon(Icons.Default.Lock, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Vault & Clean", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { vm.requestRestore() },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VaultGreen, contentColor = VaultOnGreen)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Restore & Reboot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        AboutSection()
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun StatusBanner(vm: VaultViewModel) {
    val names = vm.detectedNames
    val rooted = names.isNotEmpty()
    val bg = if (rooted) VaultGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (rooted) VaultGreen else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = bg, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(fg, CircleShape))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    if (rooted) "ROOTED via ${names.joinToString(" + ")}" else "CLEAN",
                    color = fg,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (rooted) "Root app detected on this device" else "No known root app detected",
                    color = fg.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun WarningBanner(text: String, action: (@Composable () -> Unit)? = null) {
    Surface(color = VaultOrange.copy(alpha = 0.14f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = VaultOrangeSoft, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, color = VaultOrangeText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            action?.invoke()
        }
    }
}

@Composable
private fun TrackedRow(item: TrackedItem, info: PathInfo?, onToggle: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.enabled,
                onCheckedChange = onToggle,
                colors = CheckboxDefaults.colors(checkedColor = VaultOrange, checkmarkColor = VaultOnAccent)
            )
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text(item.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.path, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                when {
                    info == null -> Text("Checking…", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    !info.exists -> Text("Not found on device", style = MaterialTheme.typography.labelSmall, color = VaultOrangeSoft)
                    else -> Text(
                        "${formatSize(info.sizeBytes)}  •  ${formatDate(info.lastModifiedMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutSection() {
    val c = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("RootVault v1.0.5  •  Made for Meta Quest rooting community", color = c, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        Text("Compatible with Tiramisu, Singularity, and Root Beer (Lantern)", color = c, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        Text("Made by @bonklabs", color = c, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SetupDialog(vm: VaultViewModel, onClose: () -> Unit) {
    val defaults = remember(vm.detected, vm.customApps) { vm.buildDefaults() }
    var selection by remember(defaults) { mutableStateOf(defaults.associate { it.path to true }) }
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .padding(20.dp)
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Welcome to RootVault", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "RootVault archives your root files, removes them from the device and reboots to a clean state. A second tap restores everything.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                when (vm.suGranted) {
                    null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = VaultOrange)
                        Spacer(Modifier.width(10.dp))
                        Text("Requesting root access… Grant RootVault superuser access when asked.", style = MaterialTheme.typography.bodySmall)
                    }
                    false -> {
                        Text("Root access is required to continue.", color = VaultOrangeSoft, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { vm.refreshRoot() }, colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)) {
                            Text("Grant root access")
                        }
                    }
                    true -> {
                        if (vm.detectedNames.isNotEmpty()) {
                            Text("Detected: ${vm.detectedNames.joinToString(", ")}", color = VaultGreen, style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text("No known root app detected. You can still vault custom modules/files.", color = VaultOrangeSoft, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Choose what to track", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        for (item in defaults) {
                            val checked = selection[item.path] ?: true
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selection = selection.toMutableMap().also { it[item.path] = !checked }
                                }
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { selection = selection.toMutableMap().also { m -> m[item.path] = it } },
                                    colors = CheckboxDefaults.colors(checkedColor = VaultOrange, checkmarkColor = VaultOnAccent)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(item.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(item.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "You can add more paths, remove paths and add custom root apps later in Manage.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Surface(color = VaultOrange.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp)) {
                            Text(
                                "This app does NOT re-root your device. After restoring, you must re-run your root app (Tiramisu/Singularity/Root Beer) to get root back, then tap Restore again to bring back your files.",
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultOrangeText
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                vm.finishSetup(defaults.filter { selection[it.path] ?: true }.map { it.copy(enabled = true) })
                                onClose()
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)
                        ) {
                            Text("Finish setup", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (vm.suGranted != true) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onClose) { Text("Later") }
                }
            }
        }
    }
}
