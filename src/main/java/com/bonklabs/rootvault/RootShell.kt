package com.bonklabs.rootvault

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class ShellResult(val code: Int, val stdout: String, val stderr: String) {
    val ok: Boolean get() = code == 0
}

object RootShell {

    private val CANDIDATES = listOf(
        arrayOf("su", "-M", "-c"),
        arrayOf("su", "--mount-master", "-c"),
        arrayOf("su", "-c"),
    )

    @Volatile
    private var suArgs: Array<String>? = null

    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun exec(cmd: String, timeoutMs: Long = 120_000): ShellResult {
        val args = suArgs ?: resolve()
        return rawExec(args, cmd, timeoutMs)
    }

    @Synchronized
    private fun resolve(): Array<String> {
        suArgs?.let { return it }
        for (candidate in CANDIDATES) {
            val r = rawExec(candidate, "id", 60_000)
            if (r.ok && r.stdout.contains("uid=0")) {
                Log.d("RootVault", "su mode: " + candidate.joinToString(" "))
                suArgs = candidate
                return candidate
            }
        }
        return CANDIDATES.last()
    }

    private fun rawExec(suArgs: Array<String>, cmd: String, timeoutMs: Long): ShellResult {
        val argv = suArgs + cmd
        val process = try {
            Runtime.getRuntime().exec(argv)
        } catch (t: Throwable) {
            Log.w("RootVault", "su exec failed: " + cmd.take(120), t)
            return ShellResult(-1, "", t.message ?: "su not found")
        }
        var outBytes = ByteArray(0)
        var errBytes = ByteArray(0)
        val tOut = Thread { outBytes = readAll(process.inputStream) }.apply { isDaemon = true; start() }
        val tErr = Thread { errBytes = readAll(process.errorStream) }.apply { isDaemon = true; start() }
        val finished = try {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            false
        }
        if (!finished) {
            process.destroy()
            Log.w("RootVault", "su timeout: " + cmd.take(120))
            return ShellResult(-2, "", "su command timed out")
        }
        tOut.join(1500)
        tErr.join(1500)
        val res = ShellResult(process.exitValue(), String(outBytes, Charsets.UTF_8), String(errBytes, Charsets.UTF_8))
        Log.d("RootVault", "su rc=${res.code} out=${res.stdout.trim().take(200)} err=${res.stderr.trim().take(200)} cmd=${cmd.take(140)}")
        return res
    }

    private fun readAll(input: InputStream): ByteArray {
        val bos = ByteArrayOutputStream()
        try {
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                bos.write(buf, 0, n)
            }
        } catch (_: Throwable) {
        }
        return bos.toByteArray()
    }

    fun isRootAvailable(): Boolean {
        val r = exec("id", 60_000)
        return r.ok && r.stdout.contains("uid=0")
    }
}
