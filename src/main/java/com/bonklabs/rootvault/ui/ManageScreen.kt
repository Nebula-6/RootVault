package com.bonklabs.rootvault.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.bonklabs.rootvault.FsEntry
import com.bonklabs.rootvault.RootApps
import com.bonklabs.rootvault.VaultViewModel

@Composable
fun ManageScreen(vm: VaultViewModel, onBack: () -> Unit) {
    var showAddPath by remember { mutableStateOf(false) }
    var showBrowser by remember { mutableStateOf(false) }
    var showAddApp by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = colors.onBackground)
            }
            Spacer(Modifier.width(4.dp))
            Text("Manage", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = colors.onBackground)
        }
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Tracked paths", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showAddPath = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add path")
                    }
                }
            }
            if (vm.tracked.isEmpty()) {
                item {
                    Text("No tracked paths. Tap \"Add path\" to add files or folders.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(vm.tracked, key = { it.path }) { item ->
                Surface(color = colors.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = item.enabled,
                            onCheckedChange = { vm.setTrackedEnabled(item.path, it) },
                            colors = CheckboxDefaults.colors(checkedColor = VaultOrange, checkmarkColor = VaultOnAccent)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(item.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.path, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { vm.removeTrackedPath(item.path) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove", tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text("Custom root apps", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showAddApp = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add app")
                    }
                }
            }
            item {
                Text(
                    "RootVault checks these package names with su and adds /data/data/<package> to the vault. Built-in packages: Tiramisu (tir.am.isu), SukiSU Nova (com.sukisu.nova), Singularity (com.lumince.singularity), Root Beer (com.rootbeergroup.rootbeer).",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (vm.customApps.isEmpty()) {
                item {
                    Text(
                        "No custom apps yet. Use \"Add app\" if your root app has a different package name than the built-in list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            items(vm.customApps, key = { "app:" + it }) { pkg ->
                Surface(color = colors.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(pkg, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                            val found = pkg in vm.detected
                            Text(
                                RootApps.dataPath(pkg) + (if (found) "  •  Detected" else "  •  Not installed"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (found) VaultGreen else colors.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { vm.removeCustomApp(pkg) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove", tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showAddPath) {
        AddPathDialog(
            onDismiss = { showAddPath = false },
            onBrowse = { showAddPath = false; showBrowser = true },
            onAdd = { vm.addTrackedPath(it); showAddPath = false }
        )
    }
    if (showBrowser) {
        RootFileBrowser(vm, onDismiss = { showBrowser = false }, onSelect = { vm.addTrackedPath(it); showBrowser = false })
    }
    if (showAddApp) {
        AddCustomAppDialog(onDismiss = { showAddApp = false }, onAdd = { vm.addCustomApp(it); showAddApp = false })
    }
}

@Composable
private fun AddPathDialog(onDismiss: () -> Unit, onBrowse: () -> Unit, onAdd: (String) -> Unit) {
    var path by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Add tracked path") },
        text = {
            Column {
                Text("Enter a full path, or browse the device with root.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = path, onValueChange = { path = it },
                    label = { Text("Path") }, placeholder = { Text("/data/...") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onBrowse, modifier = Modifier.fillMaxWidth()) { Text("Browse files (root)") }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(path) },
                enabled = path.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddCustomAppDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var pkg by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Add custom root app") },
        text = {
            Column {
                Text(
                    "Enter the package name of your root app. When it is installed, RootVault adds /data/data/<package> to the vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pkg, onValueChange = { pkg = it },
                    label = { Text("Package name") }, placeholder = { Text("com.example.rootapp") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(pkg) },
                enabled = pkg.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RootFileBrowser(vm: VaultViewModel, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    var dir by remember { mutableStateOf("/data") }
    var entries by remember { mutableStateOf<List<FsEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(dir) {
        loading = true
        failed = false
        vm.browseDir(dir) { list ->
            entries = list
            loading = false
            failed = list.isEmpty() && dir != "/"
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp).heightIn(max = 540.dp)) {
                Text("Browse device", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(dir, style = MaterialTheme.typography.bodySmall, color = VaultOrangeSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                if (dir != "/") {
                    Row(
                        Modifier.fillMaxWidth().clickable { dir = dir.substringBeforeLast('/').ifEmpty { "/" } }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("..", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp, color = VaultOrange)
                        failed || entries.isEmpty() -> Text(
                            if (failed) "Cannot read this folder. Check root access." else "Empty folder.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        else -> LazyColumn {
                            items(entries, key = { it.path }) { e ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { if (e.isDir) dir = e.path else onSelect(e.path) }.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (e.isDir) Icons.Default.List else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (e.isDir) VaultOrangeSoft else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(e.name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSelect(dir) }, colors = ButtonDefaults.buttonColors(containerColor = VaultOrange, contentColor = VaultOnAccent)) {
                        Text("Select this folder")
                    }
                }
            }
        }
    }
}
