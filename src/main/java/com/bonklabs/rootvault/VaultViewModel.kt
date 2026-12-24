package com.bonklabs.rootvault

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UiError(val title: String, val message: String)
data class RebootInfo(val title: String, val message: String)
data class VaultRequest(val paths: List<String>, val fileCount: Long, val bytes: Long)
data class OverwriteState(val stage: RestoreStage, val existing: List<String>)
data class SavedApk(val label: String, val pkg: String, val file: File)
data class RestoreHelp(val apks: List<SavedApk>)

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val engine = VaultEngine(app)
    private val main = Handler(Looper.getMainLooper())

    var suGranted by mutableStateOf<Boolean?>(null)
    var showWelcome by mutableStateOf(!prefs.welcomeSeen)
    var setupDone by mutableStateOf(prefs.setupDone)
    var tracked by mutableStateOf(prefs.loadTracked())
    var customApps by mutableStateOf(prefs.loadCustomApps())
    var detected by mutableStateOf<Set<String>>(emptySet())
    var pathInfos by mutableStateOf<Map<String, PathInfo>>(emptyMap())
    var busy by mutableStateOf<String?>(null)
    var progress by mutableStateOf<Float?>(null)
    var error by mutableStateOf<UiError?>(null)
    var vaultRequest by mutableStateOf<VaultRequest?>(null)
    var showCreatePassword by mutableStateOf(false)
    var vaultDocRequest by mutableStateOf(0)
    var restoreDocRequest by mutableStateOf(0)
    var showRestorePassword by mutableStateOf(false)
    var overwriteState by mutableStateOf<OverwriteState?>(null)
    var rebootInfo by mutableStateOf<RebootInfo?>(null)
    var pendingRestore by mutableStateOf<PendingRestore?>(prefs.loadPendingRestore())
    var showResumePrompt by mutableStateOf(false)
    var showSetup by mutableStateOf(false)
    var toastText by mutableStateOf<String?>(null)
    var restoreHelp by mutableStateOf<RestoreHelp?>(null)
    var launchInstall by mutableStateOf<File?>(null)
    var savedSecret by mutableStateOf<SavedSecret?>(prefs.loadSavedSecret())

    private var vaultSecretType: String = "password"
    private var vaultPassword: CharArray? = null
    private var vaultPaths: List<String> = emptyList()
    private var restoreUri: Uri? = null

    val detectedNames: List<String>
        get() {
            val names = ArrayList<String>()
            RootApps.KNOWN.filter { it.pkg in detected }.forEach { if (it.displayName !in names) names.add(it.displayName) }
            customApps.filter { it in detected }.forEach { if (it !in names) names.add(it) }
            return names
        }

    val noRootAppWarning: Boolean
        get() = suGranted == true && detectedNames.isEmpty()

    init {
        refreshRoot()
    }

    private fun rootPkgsToRemove(): List<String> {
        val all = RootApps.EXPLOIT_PKGS + RootApps.ROOT_MANAGER_PKGS + RootApps.KNOWN.map { it.pkg } + customApps
        return all.distinct().filter { it in detected }
    }

    fun refreshRoot() {
        viewModelScope.launch {
            suGranted = null
            val ok = withContext(Dispatchers.IO) { RootShell.isRootAvailable() }
            suGranted = ok
            if (ok) {
                val pkgs = withContext(Dispatchers.IO) { engine.listPackages() }
                detected = pkgs
                if (setupDone) {
                    ensureDetectedTracked()
                    ensureFridaTracked()
                    refreshPathInfos()
                }
                if (pendingRestore != null) showResumePrompt = true
            } else {
                val pkgs = withContext(Dispatchers.IO) { installedViaPm() }
                if (pkgs.isNotEmpty()) detected = pkgs
            }
        }
    }

    private fun installedViaPm(): Set<String> {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", "pm list packages"))
            val text = p.inputStream.bufferedReader().readText()
            p.waitFor()
            text.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }
                .toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun ensureDetectedTracked() {
        val wanted = ArrayList<Pair<String, String>>()
        RootApps.KNOWN.filter { it.pkg in detected }.forEach { wanted.add(RootApps.dataPath(it.pkg) to "${it.displayName} app data") }
        customApps.filter { it in detected }.forEach { wanted.add(RootApps.dataPath(it) to "$it app data") }
        val labels = wanted.toMap()
        var list = tracked.map { item ->
            val newLabel = labels[item.path]
            when {
                item.kind == "appdata" && newLabel != null && item.label.endsWith(" app data") && item.label != newLabel -> item.copy(label = newLabel)
                item.path == "/data/adb/modules" && item.label == "Magisk modules" -> item.copy(label = "Magisk / SukiSU modules")
                else -> item
            }
        }
        var changed = list != tracked
        for ((path, label) in wanted) {
            if (list.none { it.path == path }) {
                list = list + TrackedItem(path, label, "appdata", true)
                changed = true
            }
        }
        if (changed) {
            tracked = list
            prefs.saveTracked(list)
        }
    }

    private suspend fun ensureFridaTracked() {
        val found = withContext(Dispatchers.IO) { engine.findFridaPaths() }
        if (found.isEmpty()) return
        var list = tracked
        var changed = false
        for (p in found) {
            if (list.none { it.path == p }) {
                val name = p.substringAfterLast('/')
                val label = if (name.startsWith("frida-server")) "Frida server" else "Frida tools ($name)"
                list = list + TrackedItem(p, label, "frida", true)
                changed = true
            }
        }
        if (changed) {
            tracked = list
            prefs.saveTracked(list)
        }
    }

    fun refreshPathInfos() {
        val paths = tracked.map { it.path }
        viewModelScope.launch {
            val infos = withContext(Dispatchers.IO) { engine.queryPathInfos(paths) }
            pathInfos = pathInfos + infos
        }
    }

    fun buildDefaults(): List<TrackedItem> {
        val list = ArrayList<TrackedItem>()
        list.add(TrackedItem("/data/adb/modules", "Magisk / SukiSU modules", "module", true))
        list.add(TrackedItem("/data/local/frida-server", "Frida server", "binary", true))
        list.add(TrackedItem("/data/data/com.termux/files", "Termux environment", "termux", true))
        RootApps.KNOWN.filter { it.pkg in detected }.forEach {
            list.add(TrackedItem(RootApps.dataPath(it.pkg), "${it.displayName} app data", "appdata", true))
        }
        customApps.filter { it in detected }.forEach {
            list.add(TrackedItem(RootApps.dataPath(it), "$it app data", "appdata", true))
        }
        return list
    }

    fun finishWelcome() {
        prefs.welcomeSeen = true
        showWelcome = false
    }

    fun openWelcome() {
        showWelcome = true
    }

    fun finishSetup(selected: List<TrackedItem>) {
        tracked = selected
        prefs.saveTracked(selected)
        setupDone = true
        prefs.setupDone = true
        showSetup = false
        viewModelScope.launch {
            ensureFridaTracked()
            refreshPathInfos()
        }
    }

    fun setTrackedEnabled(path: String, enabled: Boolean) {
        val list = tracked.map { if (it.path == path) it.copy(enabled = enabled) else it }
        tracked = list
        prefs.saveTracked(list)
    }

    fun addTrackedPath(raw: String) {
        val path = raw.trim().trimEnd('/')
        if (path.isEmpty() || !path.startsWith("/")) {
            toastText = "Path must start with /"
            return
        }
        if (tracked.any { it.path == path }) {
            toastText = "Path is already tracked"
            return
        }
        val kind = when {
            path == "/data/local/frida-server" -> "binary"
            path.startsWith("/data/adb/modules") -> "module"
            path.startsWith("/data/data/") -> "appdata"
            else -> "custom"
        }
        val pkg = path.removePrefix("/data/data/").substringBefore("/")
        val label = if (kind == "appdata" && path.startsWith("/data/data/")) "$pkg data" else path.substringAfterLast('/').ifEmpty { path }
        val list = tracked + TrackedItem(path, label, kind, true)
        tracked = list
        prefs.saveTracked(list)
        refreshPathInfos()
    }

    fun removeTrackedPath(path: String) {
        val list = tracked.filter { it.path != path }
        tracked = list
        prefs.saveTracked(list)
    }

    fun addCustomApp(raw: String) {
        val pkg = raw.trim()
        if (!Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$").matches(pkg)) {
            toastText = "Enter a valid package name, for example com.example.rootapp"
            return
        }
        if (pkg in customApps || RootApps.KNOWN.any { it.pkg == pkg }) {
            toastText = "That package is already in the list"
            return
        }
        val list = customApps + pkg
        customApps = list
        prefs.saveCustomApps(list)
        viewModelScope.launch {
            val pkgs = withContext(Dispatchers.IO) { engine.listPackages() }
            detected = pkgs
            if (setupDone) {
                ensureDetectedTracked()
                refreshPathInfos()
            }
        }
    }

    fun removeCustomApp(pkg: String) {
        val list = customApps - pkg
        customApps = list
        prefs.saveCustomApps(list)
        val path = RootApps.dataPath(pkg)
        if (tracked.any { it.path == path && it.kind == "appdata" }) removeTrackedPath(path)
    }

    fun browseDir(dir: String, onResult: (List<FsEntry>) -> Unit) {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { engine.listDir(dir) }
            onResult(list)
        }
    }

    fun requestVault() {
        if (suGranted != true) {
            toastText = "Root access required. Open your root app and grant RootVault superuser access."
            return
        }
        if (!setupDone) {
            showSetup = true
            return
        }
        viewModelScope.launch {
            busy = "Checking tracked paths…"
            progress = null
            try {
                val pkgs = withContext(Dispatchers.IO) { engine.listPackages() }
                detected = pkgs
                ensureDetectedTracked()
                ensureFridaTracked()
                val paths = tracked.filter { it.enabled }.map { it.path }
                val infos = withContext(Dispatchers.IO) { engine.queryPathInfos(paths) }
                pathInfos = pathInfos + infos
                val existing = paths.filter { infos[it]?.exists == true }
                if (existing.isEmpty()) {
                    busy = null
                    error = UiError("Nothing to vault", "None of the checked paths exist on this device. Check your tracked paths in Manage.")
                    return@launch
                }
                busy = "Measuring files…"
                val (count, bytes) = withContext(Dispatchers.IO) { engine.countAndSize(existing) }
                busy = null
                vaultRequest = VaultRequest(existing, count, bytes)
            } catch (t: Throwable) {
                Log.e("RootVault", "prepare vault failed", t)
                busy = null
                error = UiError("Could not prepare vault", t.message ?: "Unknown error")
            }
        }
    }

    fun confirmVaultRequest() {
        val r = vaultRequest ?: return
        vaultRequest = null
        vaultPaths = r.paths
        showCreatePassword = true
    }

    fun cancelVaultRequest() {
        vaultRequest = null
    }

    fun submitVaultPassword(pw: CharArray, type: String) {
        showCreatePassword = false
        vaultSecretType = if (type == "pin") "pin" else "password"
        vaultPassword = pw
        vaultDocRequest++
    }

    fun cancelVaultPassword() {
        showCreatePassword = false
        vaultPaths = emptyList()
    }

    fun onVaultUri(uri: Uri?) {
        val pw = vaultPassword
        vaultPassword = null
        val paths = vaultPaths
        vaultPaths = emptyList()
        if (uri == null || pw == null) return
        viewModelScope.launch { performVault(uri, pw, paths) }
    }

    private suspend fun performVault(uri: Uri, pw: CharArray, paths: List<String>) {
        busy = "Starting…"
        progress = 0f
        try {
            val apkPkgs = rootPkgsToRemove()
            val outcome = withContext(Dispatchers.IO) {
                engine.vault(
                    paths, apkPkgs, pw, uri,
                    onStage = { s -> main.post { busy = s } },
                    onProgress = { f -> main.post { progress = f } }
                )
            }
            val saved = SavedSecret(String(pw), vaultSecretType)
            prefs.saveSavedSecret(saved)
            savedSecret = saved
            busy = "Removing original files from device…"
            progress = null
            withContext(Dispatchers.IO) { engine.deletePaths(outcome.removedPaths) }
            busy = "Removing root leftovers…"
            withContext(Dispatchers.IO) { engine.cleanupLeftovers() }
            busy = "Removing root apps…"
            val removed = withContext(Dispatchers.IO) { engine.uninstallPackages(apkPkgs) }
            if (removed.isNotEmpty()) detected = detected - removed.toSet()
            busy = "Disabling root…"
            val disable = withContext(Dispatchers.IO) { engine.disableRoot() }
            busy = null
            progress = null
            if (outcome.missing.isNotEmpty()) {
                toastText = "Skipped (not found): " + outcome.missing.joinToString(", ")
            }
            val base = if (disable == DisableOutcome.MAGISK) {
                "Root has been disabled. Your files are safely stored in the vault."
            } else {
                "Your root method does not persist across reboots. A full power-off (not just reboot) will clear it."
            }
            val appsMsg = if (removed.isNotEmpty()) {
                "\n\nRemoved root apps: " + removed.joinToString(", ") + "\nCopies of these apps are saved in the vault, so Restore can bring them back."
            } else {
                "\n\nNo root apps were found to remove."
            }
            rebootInfo = RebootInfo("Vault complete", base + appsMsg)
        } catch (t: Throwable) {
            Log.e("RootVault", "vault failed", t)
            busy = null
            progress = null
            error = UiError("Vault failed", t.message ?: "Unknown error")
        } finally {
            pw.fill('\u0000')
        }
    }

    fun requestRestore() {
        restoreDocRequest++
    }

    fun onRestoreUri(uri: Uri?) {
        if (uri == null) return
        restoreUri = uri
        showRestorePassword = true
    }

    fun submitRestorePassword(pw: CharArray) {
        val uri = restoreUri ?: return
        showRestorePassword = false
        viewModelScope.launch { prepareRestore(uri, pw) }
    }

    private suspend fun prepareRestore(uri: Uri, pw: CharArray) {
        busy = "Decrypting vault…"
        progress = null
        try {
            val stage = withContext(Dispatchers.IO) { engine.openVaultForRestore(uri, pw) }
            val rooted = withContext(Dispatchers.IO) { RootShell.isRootAvailable() }
            if (!rooted) {
                busy = "Preparing root app installers…"
                val saved = withContext(Dispatchers.IO) {
                    val dir = File(getApplication<Application>().cacheDir, "restore_apks")
                    val list = try {
                        engine.extractApks(stage, dir)
                    } catch (t: Throwable) {
                        Log.e("RootVault", "extract apks failed", t)
                        emptyList()
                    }
                    engine.discardStage(stage)
                    list
                }
                busy = null
                suGranted = false
                restoreHelp = RestoreHelp(saved.map { SavedApk(it.first.label, it.first.pkg, it.second) })
                return
            }
            suGranted = true
            val existing = withContext(Dispatchers.IO) { engine.findExisting(stage.manifest.roots.map { it.path }) }
            busy = null
            if (existing.isNotEmpty()) {
                overwriteState = OverwriteState(stage, existing)
                return
            }
            doRestore(stage)
        } catch (e: WrongPasswordException) {
            Log.w("RootVault", "restore: wrong password or corrupt vault")
            busy = null
            progress = null
            error = UiError("Could not open vault", "Wrong password, or the vault file is corrupted.")
        } catch (t: Throwable) {
            Log.e("RootVault", "open vault failed", t)
            busy = null
            progress = null
            error = UiError("Could not open vault", t.message ?: "Unknown error")
        } finally {
            pw.fill('\u0000')
        }
    }

    fun installApk(file: File) {
        launchInstall = file
    }

    fun dismissRestoreHelp() {
        restoreHelp?.apks?.forEach { try { it.file.delete() } catch (_: Throwable) {} }
        restoreHelp = null
    }

    fun confirmOverwrite() {
        val s = overwriteState ?: return
        overwriteState = null
        viewModelScope.launch { doRestore(s.stage) }
    }

    fun cancelOverwrite() {
        val s = overwriteState
        overwriteState = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                s?.stage?.decZip?.delete()
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun doRestore(stage: RestoreStage) {
        busy = "Restoring files…"
        progress = 0f
        try {
            prefs.savePendingRestore(stage.uri.toString())
            pendingRestore = prefs.loadPendingRestore()
            withContext(Dispatchers.IO) {
                engine.restore(
                    stage,
                    onStage = { s -> main.post { busy = s } },
                    onProgress = { f -> main.post { progress = f } }
                )
            }
            prefs.clearPendingRestore()
            pendingRestore = null
            busy = "Deleting old vault file…"
            val deleted = withContext(Dispatchers.IO) { engine.deleteVaultFile(stage.uri) }
            busy = null
            progress = null
            val pkgs = withContext(Dispatchers.IO) { engine.listPackages() }
            detected = pkgs
            val zipMsg = if (deleted) {
                "The old vault file was deleted from your device."
            } else {
                "RootVault could not delete the old vault file. Delete it yourself if you do not need it."
            }
            rebootInfo = RebootInfo(
                "Restore complete",
                "All vault files were extracted back to their original paths, and saved root apps were installed again.\n\n$zipMsg\n\nAfter reboot, re-run your root app to restore root, then open RootVault and tap Restore again if any files need re-applying."
            )
        } catch (t: Throwable) {
            Log.e("RootVault", "restore failed", t)
            busy = null
            progress = null
            error = UiError(
                "Restore did not finish",
                (t.message ?: "Unknown error") + "\n\nThe restore is marked as incomplete. Open RootVault again to resume it."
            )
        }
    }

    fun resumeRestore() {
        val p = pendingRestore ?: return
        showResumePrompt = false
        restoreUri = Uri.parse(p.uri)
        showRestorePassword = true
    }

    fun dismissResume() {
        showResumePrompt = false
        prefs.clearPendingRestore()
        pendingRestore = null
    }

    fun rebootNow() {
        rebootInfo = null
        viewModelScope.launch(Dispatchers.IO) { engine.reboot() }
    }
}
