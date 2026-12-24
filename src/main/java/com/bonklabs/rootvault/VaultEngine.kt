package com.bonklabs.rootvault

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.JsonReader
import android.util.Log
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.archivers.zip.Zip64Mode
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.Date

data class PathInfo(val path: String, val exists: Boolean, val isDir: Boolean, val sizeBytes: Long, val lastModifiedMs: Long)
data class FsEntry(val name: String, val path: String, val isDir: Boolean)
data class ManifestEntry(val name: String, val type: String, val mode: Int, val mtime: Long, val link: String?, val size: Long = 0)
data class ManifestRoot(val path: String, val uidGid: String, val context: String)
data class VaultApk(val pkg: String, val label: String)
data class VaultManifest(val created: Long, val roots: List<ManifestRoot>, val entries: List<ManifestEntry>, val apks: List<VaultApk> = emptyList())
data class VaultOutcome(val missing: List<String>, val removedPaths: List<String>, val fileCount: Long, val bytes: Long)
data class RestoreStage(val uri: Uri, val decZip: File, val manifest: VaultManifest)

class VaultException(message: String) : Exception(message)

class VaultEngine(private val ctx: Context) {

    private val cache: File get() = ctx.cacheDir

    fun listPackages(): Set<String> {
        val r = RootShell.exec("pm list packages", 120_000)
        if (!r.ok) return emptySet()
        return r.stdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun queryPathInfos(paths: List<String>): Map<String, PathInfo> {
        if (paths.isEmpty()) return emptyMap()
        val list = paths.joinToString(" ") { RootShell.quote(it) }
        val script = "for p in $list; do " +
            "if [ -e \"\$p\" ]; then " +
            "st=\$(stat -c '%F|%s|%Y' \"\$p\" 2>/dev/null); " +
            "du=\$(du -sk \"\$p\" 2>/dev/null | cut -f1); " +
            "echo \"E|\$p|\$st|\$du\"; " +
            "else echo \"M|\$p\"; fi; done"
        val r = RootShell.exec(script, 120_000)
        val out = HashMap<String, PathInfo>()
        for (raw in r.stdout.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("M|")) {
                val p = line.removePrefix("M|")
                out[p] = PathInfo(p, false, false, 0, 0)
                continue
            }
            if (!line.startsWith("E|")) continue
            val parts = line.split("|", limit = 6)
            if (parts.size < 6) continue
            val path = parts[1]
            val typeText = parts[2]
            val statSize = parts[3].toLongOrNull() ?: 0L
            val mtime = (parts[4].toLongOrNull() ?: 0L) * 1000L
            val duKb = parts[5].toLongOrNull() ?: 0L
            val isDir = typeText.contains("directory")
            val size = if (isDir) duKb * 1024L else statSize
            out[path] = PathInfo(path, true, isDir, size, mtime)
        }
        return out
    }

    fun findFridaPaths(): List<String> {
        val r = RootShell.exec(
            "find /data/local /data/local/tmp /data/adb -maxdepth 4 \\( -iname 'frida-server*' -o -iname 'frida-inject*' -o -iname 'frida-gadget*' \\) 2>/dev/null",
            60_000
        )
        if (!r.ok) return emptyList()
        val out = LinkedHashSet<String>()
        for (raw in r.stdout.lineSequence()) {
            val p = raw.trim()
            if (!p.startsWith("/") || p == "/" || !p.contains("frida", ignoreCase = true)) continue
            val name = p.substringAfterLast('/')
            out.add(if (name.startsWith("frida-server")) p else p.substringBeforeLast('/'))
        }
        return out.toList()
    }

    fun findExisting(paths: List<String>): List<String> {
        if (paths.isEmpty()) return emptyList()
        val list = paths.joinToString(" ") { RootShell.quote(it) }
        val script = "for p in $list; do if [ -e \"\$p\" ]; then echo \"E|\$p\"; fi; done"
        val r = RootShell.exec(script, 120_000)
        val found = r.stdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("E|") }
            .map { it.removePrefix("E|") }
            .toSet()
        return paths.filter { it in found }
    }

    fun countAndSize(paths: List<String>): Pair<Long, Long> {
        if (paths.isEmpty()) return 0L to 0L
        val list = paths.joinToString(" ") { RootShell.quote(it) }
        val c = RootShell.exec("find $list -type f 2>/dev/null | wc -l", 300_000)
        val count = c.stdout.trim().toLongOrNull() ?: 0L
        val s = RootShell.exec("du -sk $list 2>/dev/null | awk '{s+=\$1} END {printf \"%d\", s*1024}'", 300_000)
        val bytes = s.stdout.trim().toLongOrNull() ?: 0L
        return count to bytes
    }

    fun listDir(dir: String): List<FsEntry> {
        val r = RootShell.exec("cd ${RootShell.quote(dir)} 2>/dev/null && ls -1pa 2>/dev/null", 60_000)
        if (!r.ok) return emptyList()
        val entries = ArrayList<FsEntry>()
        for (raw in r.stdout.lineSequence()) {
            val name = raw.trimEnd('\r')
            if (name.isEmpty() || name == "." || name == "..") continue
            val isDir = name.endsWith("/")
            val clean = name.trimEnd('/')
            if (clean.isEmpty()) continue
            entries.add(FsEntry(clean, if (dir == "/") "/$clean" else "$dir/$clean", isDir))
        }
        return entries.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    fun vault(
        paths: List<String>,
        apkPkgs: List<String>,
        password: CharArray,
        uri: Uri,
        onStage: (String) -> Unit,
        onProgress: (Float) -> Unit
    ): VaultOutcome {
        val stageTar = File(cache, "stage_vault.tar")
        val plainZip = File(cache, "vault_plain.zip")
        val encFile = File(cache, "vault_enc.bin")
        val manFile = File(cache, "vault_manifest.json")
        val apkDir = File(cache, "vault_apks")
        try {
            cleanup(stageTar)
            cleanup(plainZip)
            cleanup(encFile)
            cleanup(manFile)
            deleteRecursive(apkDir)
            val existing = findExisting(paths)
            val missing = paths.filter { it !in existing }
            if (existing.isEmpty()) throw VaultException("None of the tracked paths exist on this device.")

            val pkgs = existing
                .filter { it.startsWith("/data/data/") }
                .map { it.removePrefix("/data/data/").substringBefore("/") }
                .filter { it.isNotEmpty() }
                .distinct()
            if (pkgs.isNotEmpty()) {
                RootShell.exec(pkgs.joinToString("; ") { "am force-stop ${RootShell.quote(it)}" }, 60_000)
            }

            val roots = captureRoots(existing)
            onStage("Archiving files…")
            stageTar(existing, stageTar)
            onStage("Saving root app installers…")
            val apks = collectRootApks(apkPkgs, apkDir)
            onStage("Building vault…")
            val entries = readManifestEntries(stageTar)
            if (entries.isEmpty()) throw VaultException("The tracked paths are empty. Nothing to vault.")
            val manifest = VaultManifest(System.currentTimeMillis(), roots, entries, apks.map { it.first })
            val total = entries.filter { it.type == "f" }.sumOf { it.size }
            val fileCount = entries.count { it.type == "f" }.toLong()

            writeManifestJson(manifest, manFile)
            writeZip(stageTar, plainZip, manFile, total, apks) { f -> onProgress(f * 0.85f) }

            onStage("Encrypting vault (AES-256)…")
            val zipLen = plainZip.length().coerceAtLeast(1L)
            FileOutputStream(encFile).use { rawOut ->
                BufferedOutputStream(rawOut, 64 * 1024).use { bos ->
                    FileInputStream(plainZip).use { fis ->
                        val bin = BufferedInputStream(fis)
                        var done = 0L
                        val counting = object : InputStream() {
                            override fun read(): Int = bin.read()
                            override fun read(b: ByteArray, off: Int, len: Int): Int {
                                val n = bin.read(b, off, len)
                                if (n > 0) {
                                    done += n
                                    onProgress(0.85f + 0.15f * (done.toFloat() / zipLen).coerceAtMost(1f))
                                }
                                return n
                            }
                        }
                        VaultCrypto.encrypt(counting, bos, password)
                    }
                }
            }
            onStage("Saving vault file…")
            saveToUri(encFile, uri)
            onProgress(1f)
            return VaultOutcome(missing, existing, fileCount, total)
        } finally {
            cleanup(stageTar)
            cleanup(plainZip)
            cleanup(encFile)
            cleanup(manFile)
            deleteRecursive(apkDir)
        }
    }

    private fun saveToUri(file: File, uri: Uri) {
        var streamError: Throwable? = null
        try {
            val out = ctx.contentResolver.openOutputStream(uri, "wt")
                ?: ctx.contentResolver.openOutputStream(uri, "w")
            if (out != null) {
                out.use { o ->
                    BufferedOutputStream(o, 64 * 1024).use { bos ->
                        FileInputStream(file).use { ins -> ins.copyTo(bos, 64 * 1024) }
                    }
                }
                val sizeOk = try {
                    val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
                    if (pfd != null) {
                        val sz = pfd.statSize
                        pfd.close()
                        sz < 0 || sz == file.length()
                    } else {
                        true
                    }
                } catch (_: Throwable) {
                    true
                }
                if (sizeOk) return
                streamError = IOException("The saved file is incomplete.")
            } else {
                streamError = IOException("The chosen location cannot be opened for writing.")
            }
        } catch (t: Throwable) {
            Log.w("RootVault", "save vault via provider failed: ${t.message}")
            streamError = t
        }
        try {
            ctx.contentResolver.delete(uri, null, null)
        } catch (_: Throwable) {
        }
        val path = toRootPath(resolveDocumentPath(uri))
        if (path != null) {
            Log.w("RootVault", "saving vault through root path: $path")
            val parent = path.substringBeforeLast('/', "")
            val expected = file.length()
            val cmd = (if (parent.isNotEmpty()) "mkdir -p ${RootShell.quote(parent)}; " else "") +
                "cat ${RootShell.quote(file.absolutePath)} > ${RootShell.quote(path)}; " +
                "chmod 0666 ${RootShell.quote(path)} 2>/dev/null; " +
                "chown media_rw:media_rw ${RootShell.quote(path)} 2>/dev/null; " +
                "restorecon ${RootShell.quote(path)} 2>/dev/null; " +
                "[ \"\$(stat -c %s ${RootShell.quote(path)} 2>/dev/null)\" = \"$expected\" ] && echo SAVED"
            val r = RootShell.exec(cmd, 900_000)
            if (r.stdout.contains("SAVED")) return
        }
        val detail = streamError?.message?.take(120)?.let { " ($it)" } ?: ""
        throw VaultException("Could not save the vault file to the chosen location. Choose the Download folder or another folder on this device, then try again.$detail")
    }

    private fun resolveDocumentPath(uri: Uri): String? {
        if (uri.scheme == "file") return uri.path
        try {
            if (uri.authority == "com.android.externalstorage.documents") {
                val docId = DocumentsContract.getDocumentId(uri)
                val parts = docId.split(":", limit = 2)
                if (parts.size == 2) {
                    val vol = parts[0]
                    val rel = parts[1]
                    return when {
                        vol.equals("primary", true) -> "/storage/emulated/0/$rel"
                        vol.equals("raw", true) -> if (rel.startsWith("/")) rel else "/$rel"
                        else -> "/storage/$vol/$rel"
                    }
                }
            }
            if (uri.authority == "media" || uri.authority?.endsWith(".media") == true) {
                val projection = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
                ctx.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val name = c.getString(0)
                        val rel = (c.getString(1) ?: "").trim('/')
                        if (!name.isNullOrEmpty()) {
                            return "/storage/emulated/0/" + (if (rel.isNotEmpty()) "$rel/" else "") + name
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w("RootVault", "resolve document path failed: ${t.message}")
        }
        return null
    }

    private fun toRootPath(path: String?): String? {
        if (path == null || !path.startsWith("/") || path.contains("..")) return null
        return when {
            path.startsWith("/storage/emulated/0/") -> "/data/media/0/" + path.removePrefix("/storage/emulated/0/")
            path.startsWith("/storage/self/primary/") -> "/data/media/0/" + path.removePrefix("/storage/self/primary/")
            path.startsWith("/sdcard/") -> "/data/media/0/" + path.removePrefix("/sdcard/")
            else -> path
        }
    }

    fun deleteVaultFile(uri: Uri): Boolean {
        try {
            if (ctx.contentResolver.delete(uri, null, null) > 0) return true
        } catch (t: Throwable) {
            Log.w("RootVault", "delete vault via provider failed: ${t.message}")
        }
        try {
            if (DocumentsContract.deleteDocument(ctx.contentResolver, uri)) return true
        } catch (_: Throwable) {
        }
        val rootPath = toRootPath(resolveDocumentPath(uri)) ?: return false
        val r = RootShell.exec(
            "rm -f ${RootShell.quote(rootPath)}; [ ! -e ${RootShell.quote(rootPath)} ] && echo GONE",
            60_000
        )
        return r.stdout.contains("GONE")
    }

    private fun collectRootApks(pkgs: List<String>, dir: File): List<Pair<VaultApk, File>> {
        if (pkgs.isEmpty()) return emptyList()
        dir.mkdirs()
        val out = ArrayList<Pair<VaultApk, File>>()
        for (pkg in pkgs.distinct()) {
            val p = RootShell.exec("pm path ${RootShell.quote(pkg)}", 30_000)
            val apkPath = p.stdout.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("package:") }
                ?.removePrefix("package:")
                ?.trim()
                ?: continue
            if (!apkPath.startsWith("/")) continue
            val dest = File(dir, "$pkg.apk")
            cleanup(dest)
            RootShell.exec(
                "cp ${RootShell.quote(apkPath)} ${RootShell.quote(dest.absolutePath)}; chmod 0644 ${RootShell.quote(dest.absolutePath)}",
                180_000
            )
            if (!dest.exists() || dest.length() == 0L) continue
            out.add(VaultApk(pkg, RootApps.nameFor(pkg)) to dest)
        }
        return out
    }

    fun cleanupLeftovers() {
        RootShell.exec("rm -rf " + RootApps.TMP_LEFTOVERS.joinToString(" ") { RootShell.quote(it) } + " >/dev/null 2>&1; true", 180_000)
    }

    fun uninstallPackages(pkgs: List<String>): List<String> {
        if (pkgs.isEmpty()) return emptyList()
        val installed = listPackages()
        val targets = pkgs.distinct().filter { it in installed }
        if (targets.isEmpty()) return emptyList()
        val users = listUserIds()
        val sb = StringBuilder()
        for (u in users) {
            for (pkg in targets) sb.append("pm uninstall --user $u ${RootShell.quote(pkg)} >/dev/null 2>&1; ")
        }
        RootShell.exec(sb.toString(), 300_000)
        val after = listPackages()
        return targets.filter { it !in after }
    }

    private fun listUserIds(): List<Int> {
        val r = RootShell.exec("pm list users", 60_000)
        val ids = Regex("UserInfo\\{(\\d+):").findAll(r.stdout).map { it.groupValues[1].toInt() }.toList()
        return ids.ifEmpty { listOf(0) }
    }

    fun installApk(file: File): Boolean {
        if (!file.exists()) return false
        val r = RootShell.exec("pm install -r ${RootShell.quote(file.absolutePath)}", 300_000)
        return r.stdout.contains("Success") || r.ok
    }

    fun extractApks(stage: RestoreStage, dir: File): List<Pair<VaultApk, File>> {
        val out = ArrayList<Pair<VaultApk, File>>()
        if (stage.manifest.apks.isEmpty()) return out
        deleteRecursive(dir)
        dir.mkdirs()
        ZipFile(stage.decZip).use { zf ->
            for (a in stage.manifest.apks) {
                val ze = zf.getEntry("apks/${a.pkg}.apk") ?: continue
                val f = File(dir, "${a.pkg}.apk")
                zf.getInputStream(ze).use { ins -> FileOutputStream(f).use { fos -> ins.copyTo(fos, 64 * 1024) } }
                out.add(a to f)
            }
        }
        return out
    }

    fun discardStage(stage: RestoreStage) {
        cleanup(stage.decZip)
    }

    fun deletePaths(paths: List<String>) {
        if (paths.isEmpty()) return
        val r = RootShell.exec("rm -rf " + paths.joinToString(" ") { RootShell.quote(it) }, 600_000)
        if (!r.ok) {
            throw VaultException("Vault was saved, but removing the original files failed: " + r.stderr.trim().take(200))
        }
    }

    private fun captureRoots(paths: List<String>): List<ManifestRoot> {
        val list = paths.joinToString(" ") { RootShell.quote(it) }
        val script = "for p in $list; do if [ -e \"\$p\" ]; then " +
            "ug=\$(stat -c '%u:%g' \"\$p\" 2>/dev/null); " +
            "ctx=\$(ls -Zd \"\$p\" 2>/dev/null | awk '{print \$1}'); " +
            "echo \"R|\$p|\$ug|\$ctx\"; fi; done"
        val r = RootShell.exec(script, 120_000)
        val out = ArrayList<ManifestRoot>()
        for (raw in r.stdout.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("R|")) continue
            val parts = line.split("|")
            if (parts.size < 4) continue
            out.add(ManifestRoot(parts[1], parts[2], parts[3]))
        }
        for (p in paths) if (out.none { it.path == p }) out.add(ManifestRoot(p, "0:0", ""))
        return out
    }

    private fun stageTar(paths: List<String>, stageFile: File) {
        val rel = paths.joinToString(" ") { RootShell.quote(it.trimStart('/')) }
        val r = RootShell.exec("cd / && tar -cf ${RootShell.quote(stageFile.absolutePath)} $rel; chmod 0666 ${RootShell.quote(stageFile.absolutePath)} 2>/dev/null", 900_000)
        if (!stageFile.exists() || stageFile.length() == 0L) {
            cleanup(stageFile)
            throw VaultException("Could not read the tracked files: " + r.stderr.trim().take(240))
        }
    }

    private fun readManifestEntries(stage: File): List<ManifestEntry> {
        val out = ArrayList<ManifestEntry>()
        TarArchiveInputStream(BufferedInputStream(FileInputStream(stage))).use { tis ->
            while (true) {
                val e = tis.nextEntry ?: break
                val rel = normalizeRel(e.name)
                if (rel.isEmpty()) continue
                when {
                    e.isDirectory -> {
                        val m = (e.mode and 0xFFF).let { if (it == 0) 0x1ED else it }
                        out.add(ManifestEntry(rel, "d", m, e.modTime.time, null, 0))
                    }
                    e.isSymbolicLink -> out.add(ManifestEntry(rel, "l", 0x1FF, e.modTime.time, e.linkName, 0L))
                    e.isFile -> {
                        val m = (e.mode and 0xFFF).let { if (it == 0) 0x1A4 else it }
                        out.add(ManifestEntry(rel, "f", m, e.modTime.time, null, e.size))
                    }
                }
            }
        }
        return out
    }

    private fun writeZip(
        stage: File,
        zipOut: File,
        manifestFile: File,
        totalBytes: Long,
        apks: List<Pair<VaultApk, File>>,
        onProgress: (Float) -> Unit
    ) {
        ZipArchiveOutputStream(zipOut).use { zos ->
            zos.setUseZip64(Zip64Mode.AsNeeded)
            val me = ZipArchiveEntry("manifest.json")
            me.size = manifestFile.length()
            zos.putArchiveEntry(me)
            FileInputStream(manifestFile).use { it.copyTo(zos, 64 * 1024) }
            zos.closeArchiveEntry()
            var done = 0L
            val buf = ByteArray(64 * 1024)
            TarArchiveInputStream(BufferedInputStream(FileInputStream(stage))).use { tis ->
                while (true) {
                    val e = tis.nextEntry ?: break
                    val rel = normalizeRel(e.name)
                    if (rel.isEmpty()) continue
                    if (e.isDirectory) {
                        val ze = ZipArchiveEntry("files/$rel/")
                        ze.size = 0
                        zos.putArchiveEntry(ze)
                        zos.closeArchiveEntry()
                    } else if (e.isFile) {
                        val ze = ZipArchiveEntry("files/$rel")
                        ze.size = e.size
                        zos.putArchiveEntry(ze)
                        while (true) {
                            val n = tis.read(buf)
                            if (n < 0) break
                            zos.write(buf, 0, n)
                            done += n
                            if (totalBytes > 0) onProgress((done.toFloat() / totalBytes).coerceAtMost(1f))
                        }
                        zos.closeArchiveEntry()
                    }
                }
            }
            for ((apk, file) in apks) {
                val ze = ZipArchiveEntry("apks/${apk.pkg}.apk")
                ze.size = file.length()
                zos.putArchiveEntry(ze)
                FileInputStream(file).use { it.copyTo(zos, 64 * 1024) }
                zos.closeArchiveEntry()
            }
        }
    }

    private fun writeManifestJson(m: VaultManifest, out: File) {
        BufferedWriter(OutputStreamWriter(FileOutputStream(out), Charsets.UTF_8), 64 * 1024).use { w ->
            w.write("{\"format\":1,\"app\":\"RootVault\",\"version\":\"1.0.0\",\"created\":")
            w.write(m.created.toString())
            w.write(",\"roots\":[")
            var first = true
            for (r in m.roots) {
                if (!first) w.write(",")
                first = false
                w.write("{\"p\":")
                writeJsonString(w, r.path)
                w.write(",\"ug\":")
                writeJsonString(w, r.uidGid)
                w.write(",\"ctx\":")
                writeJsonString(w, r.context)
                w.write("}")
            }
            w.write("],\"entries\":[")
            first = true
            for (e in m.entries) {
                if (!first) w.write(",")
                first = false
                w.write("{\"n\":")
                writeJsonString(w, e.name)
                w.write(",\"t\":")
                writeJsonString(w, e.type)
                w.write(",\"m\":")
                w.write(e.mode.toString())
                w.write(",\"mt\":")
                w.write(e.mtime.toString())
                if (e.link != null) {
                    w.write(",\"lnk\":")
                    writeJsonString(w, e.link)
                }
                w.write("}")
            }
            w.write("],\"apks\":[")
            first = true
            for (a in m.apks) {
                if (!first) w.write(",")
                first = false
                w.write("{\"pkg\":")
                writeJsonString(w, a.pkg)
                w.write(",\"label\":")
                writeJsonString(w, a.label)
                w.write("}")
            }
            w.write("]}")
            w.flush()
        }
    }

    private fun writeJsonString(w: java.io.Writer, s: String) {
        w.write("\"")
        for (ch in s) {
            when (ch) {
                '"' -> w.write("\\\"")
                '\\' -> w.write("\\\\")
                '\b' -> w.write("\\b")
                '\u000C' -> w.write("\\f")
                '\n' -> w.write("\\n")
                '\r' -> w.write("\\r")
                '\t' -> w.write("\\t")
                else -> if (ch.code < 0x20) {
                    w.write("\\u")
                    w.write(String.format("%04x", ch.code))
                } else {
                    w.write(ch.code)
                }
            }
        }
        w.write("\"")
    }

    private fun parseManifest(input: InputStream): VaultManifest {
        var format = 0
        var created = 0L
        val entries = ArrayList<ManifestEntry>()
        val roots = ArrayList<ManifestRoot>()
        val apks = ArrayList<VaultApk>()
        val reader = JsonReader(BufferedReader(InputStreamReader(input, Charsets.UTF_8), 64 * 1024))
        reader.use { r ->
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "format" -> format = r.nextInt()
                    "created" -> created = r.nextLong()
                    "roots" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            var p = ""
                            var ug = ""
                            var ctx = ""
                            r.beginObject()
                            while (r.hasNext()) {
                                when (r.nextName()) {
                                    "p" -> p = r.nextString() ?: ""
                                    "ug" -> ug = r.nextString() ?: ""
                                    "ctx" -> ctx = r.nextString() ?: ""
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                            roots.add(ManifestRoot(p, ug, ctx))
                        }
                        r.endArray()
                    }
                    "entries" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            var name = ""
                            var type = "f"
                            var mode = 0x1A4
                            var mtime = 0L
                            var link: String? = null
                            r.beginObject()
                            while (r.hasNext()) {
                                when (r.nextName()) {
                                    "n" -> name = r.nextString() ?: ""
                                    "t" -> type = r.nextString() ?: "f"
                                    "m" -> mode = r.nextInt()
                                    "mt" -> mtime = r.nextLong()
                                    "lnk" -> link = r.nextString()
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                            entries.add(ManifestEntry(name, type, mode, mtime, link, 0))
                        }
                        r.endArray()
                    }
                    "apks" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            var pkg = ""
                            var label = ""
                            r.beginObject()
                            while (r.hasNext()) {
                                when (r.nextName()) {
                                    "pkg" -> pkg = r.nextString() ?: ""
                                    "label" -> label = r.nextString() ?: pkg
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                            apks.add(VaultApk(pkg, label.ifEmpty { pkg }))
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        if (format != 1) throw VaultException("Unsupported vault format.")
        return VaultManifest(created, roots, entries, apks)
    }

    @Throws(WrongPasswordException::class)
    fun openVaultForRestore(uri: Uri, password: CharArray): RestoreStage {
        val dec = File(cache, "vault_restore.zip")
        cleanup(dec)
        val ins = ctx.contentResolver.openInputStream(uri)
            ?: throw VaultException("Cannot open the selected vault file.")
        try {
            ins.use { raw ->
                BufferedInputStream(raw).use { bin ->
                    FileOutputStream(dec).use { fos ->
                        BufferedOutputStream(fos).use { bos ->
                            VaultCrypto.decrypt(bin, bos, password)
                        }
                    }
                }
            }
        } catch (e: WrongPasswordException) {
            cleanup(dec)
            throw e
        } catch (e: IOException) {
            cleanup(dec)
            throw VaultException("Could not read the vault file.")
        }
        val manifest = try {
            readManifestFromZip(dec)
        } catch (e: VaultException) {
            cleanup(dec)
            throw e
        } catch (t: Throwable) {
            cleanup(dec)
            throw VaultException("The vault archive is corrupted.")
        }
        return RestoreStage(uri, dec, manifest)
    }

    private fun readManifestFromZip(dec: File): VaultManifest {
        ZipFile(dec).use { zf ->
            val entry = zf.getEntry("manifest.json") ?: throw VaultException("This file is not a RootVault vault.")
            return zf.getInputStream(entry).use { ins -> parseManifest(ins) }
        }
    }

    fun restore(stage: RestoreStage, onStage: (String) -> Unit, onProgress: (Float) -> Unit) {
        val manifest = stage.manifest
        val stageDir = File(cache, "restore_stage")
        val tarFile = File(cache, "restore.tar")
        val permSh = File(cache, "restore_perms.sh")
        deleteRecursive(stageDir)
        cleanup(tarFile)
        cleanup(permSh)
        try {
            stageDir.mkdirs()
            val total = manifest.entries.filter { it.type == "f" }.sumOf { it.size }.coerceAtLeast(1L)
            var done = 0L
            val buf = ByteArray(64 * 1024)

            onStage("Unpacking vault…")
            ZipFile(stage.decZip).use { zf ->
                for (e in manifest.entries) {
                    if (e.type != "f") continue
                    val rel = normalizeRel(e.name)
                    if (rel.isEmpty()) throw VaultException("Vault contains an unsafe path.")
                    val dest = File(stageDir, rel)
                    dest.parentFile?.mkdirs()
                    val ze = zf.getEntry("files/$rel") ?: throw VaultException("Vault is missing file: $rel")
                    zf.getInputStream(ze).use { ins ->
                        FileOutputStream(dest).use { fos ->
                            while (true) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                fos.write(buf, 0, n)
                                done += n
                                if (e.size > 0) onProgress((done.toFloat() / total).coerceAtMost(0.5f))
                            }
                        }
                    }
                    dest.setLastModified(e.mtime)
                }
            }

            if (manifest.apks.isNotEmpty()) {
                onStage("Installing root apps…")
                val apkDir = File(cache, "restore_apks")
                deleteRecursive(apkDir)
                apkDir.mkdirs()
                ZipFile(stage.decZip).use { zf ->
                    for (a in manifest.apks) {
                        val ze = zf.getEntry("apks/${a.pkg}.apk") ?: continue
                        val f = File(apkDir, "${a.pkg}.apk")
                        zf.getInputStream(ze).use { ins -> FileOutputStream(f).use { fos -> ins.copyTo(fos, 64 * 1024) } }
                        installApk(f)
                    }
                }
                deleteRecursive(apkDir)
            }

            onStage("Preparing restore…")
            writeRestoreTar(manifest, stageDir, tarFile)

            val pkgs = manifest.roots
                .filter { it.path.startsWith("/data/data/") }
                .map { it.path.removePrefix("/data/data/").substringBefore("/") }
                .filter { it.isNotEmpty() }
                .distinct()
            if (pkgs.isNotEmpty()) {
                RootShell.exec(pkgs.joinToString("; ") { "am force-stop ${RootShell.quote(it)}" }, 60_000)
            }

            onStage("Writing files to device…")
            val r = RootShell.exec("cd / && tar -xf ${RootShell.quote(tarFile.absolutePath)}", 900_000)
            if (r.code != 0) {
                val msg = r.stderr.trim().ifEmpty { "tar failed with code ${r.code}" }
                throw VaultException("Could not extract files: " + msg.take(240))
            }

            onStage("Setting permissions…")
            permSh.writeText(buildPermScript(manifest))
            val p = RootShell.exec("sh ${RootShell.quote(permSh.absolutePath)}", 900_000)
            if (!p.ok) {
                throw VaultException("Files were restored, but setting permissions failed: " + p.stderr.trim().take(200))
            }
            onProgress(1f)
        } finally {
            deleteRecursive(stageDir)
            cleanup(tarFile)
            cleanup(permSh)
            cleanup(stage.decZip)
        }
    }

    private fun writeRestoreTar(manifest: VaultManifest, stageDir: File, tarFile: File) {
        val dirs = manifest.entries.filter { it.type == "d" }.sortedBy { it.name }
        val links = manifest.entries.filter { it.type == "l" }.sortedBy { it.name }
        val files = manifest.entries.filter { it.type == "f" }.sortedBy { it.name }
        TarArchiveOutputStream(BufferedOutputStream(FileOutputStream(tarFile), 64 * 1024)).use { tos ->
            tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tos.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
            for (e in dirs) {
                val te = TarArchiveEntry(e.name + "/")
                te.mode = e.mode
                te.modTime = Date(e.mtime)
                te.size = 0
                tos.putArchiveEntry(te)
                tos.closeArchiveEntry()
            }
            for (e in links) {
                val te = TarArchiveEntry(e.name, TarConstants.LF_SYMLINK)
                te.mode = 0x1FF
                te.modTime = Date(e.mtime)
                te.linkName = e.link ?: ""
                te.size = 0
                tos.putArchiveEntry(te)
                tos.closeArchiveEntry()
            }
            for (e in files) {
                val f = File(stageDir, e.name)
                if (!f.exists()) throw VaultException("Missing staged file: ${e.name}")
                val te = TarArchiveEntry(e.name)
                te.mode = e.mode
                te.modTime = Date(e.mtime)
                te.size = f.length()
                tos.putArchiveEntry(te)
                FileInputStream(f).use { it.copyTo(tos, 64 * 1024) }
                tos.closeArchiveEntry()
            }
        }
    }

    private fun buildPermScript(m: VaultManifest): String {
        val sb = StringBuilder("#!/system/bin/sh\n")
        for (r in m.roots) {
            if (Regex("^\\d+:\\d+$").matches(r.uidGid)) {
                sb.append("chown -Rh ${r.uidGid} ${RootShell.quote(r.path)} 2>/dev/null\n")
            }
        }
        for (e in m.entries) {
            val mode = restoreMode(e, m.roots) ?: continue
            sb.append("chmod ${Integer.toOctalString(mode)} ${RootShell.quote("/" + e.name)} 2>/dev/null\n")
        }
        for (r in m.roots) {
            if (Regex("^[A-Za-z0-9_:,]+$").matches(r.context)) {
                sb.append("chcon -R ${RootShell.quote(r.context)} ${RootShell.quote(r.path)} 2>/dev/null || restorecon -R ${RootShell.quote(r.path)} 2>/dev/null\n")
            } else {
                sb.append("restorecon -R ${RootShell.quote(r.path)} 2>/dev/null\n")
            }
        }
        return sb.toString()
    }

    private fun restoreMode(e: ManifestEntry, roots: List<ManifestRoot>): Int? {
        if (e.type == "l") return null
        val path = "/" + e.name
        val isDir = e.type == "d"
        val exec = (e.mode and 0b001_001_001) != 0
        val underAppData = roots.any { r ->
            r.path.startsWith("/data/data/") && (path == r.path || path.startsWith(r.path.trimEnd('/') + "/"))
        }
        if (underAppData) {
            return if (isDir) 0x1C0 else if (exec) 0x1ED else 0x180
        }
        val underModules = path == "/data/adb/modules" || path.startsWith("/data/adb/modules/")
        if (underModules) {
            if (isDir) return 0x1C0
            val fn = path.substringAfterLast('/')
            return if (exec || fn in MODULE_EXEC_FILES) 0x1ED else 0x1A4
        }
        return if (isDir) 0x1ED else if (exec) 0x1ED else 0x1A4
    }

    fun hasMagisk(): Boolean {
        val r = RootShell.exec("[ -d /data/adb/magisk ] && echo MAGISK || echo OTHER", 30_000)
        return r.stdout.contains("MAGISK")
    }

    fun disableRoot(): DisableOutcome {
        if (hasMagisk()) {
            val d = RootShell.exec("magisk --disable", 60_000)
            if (!d.ok) RootShell.exec("echo 0 > /data/adb/magisk/.disable", 30_000)
            return DisableOutcome.MAGISK
        }
        return DisableOutcome.NON_PERSISTENT
    }

    fun reboot() {
        RootShell.exec("sync && reboot", 20_000)
    }

    private fun normalizeRel(name: String): String {
        val n = name.replace('\\', '/').trimStart('/').removeSuffix("/")
        val parts = n.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return ""
        return parts.joinToString("/")
    }

    private fun cleanup(f: File) {
        try {
            if (f.exists()) f.delete()
        } catch (_: Throwable) {
        }
    }

    private fun deleteRecursive(f: File) {
        try {
            if (f.isDirectory) f.listFiles()?.forEach { deleteRecursive(it) }
            f.delete()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private val MODULE_EXEC_FILES = setOf(
            "service.sh", "post-fs-data.sh", "uninstall.sh", "action.sh",
            "customize.sh", "post-mount.sh", "boot-completed.sh", "task.sh"
        )
    }
}
