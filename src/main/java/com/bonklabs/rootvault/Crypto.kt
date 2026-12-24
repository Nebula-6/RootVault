package com.bonklabs.rootvault

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : Exception("Wrong password or corrupted vault")

object VaultCrypto {
    private val MAGIC = "RVLT1".toByteArray(Charsets.US_ASCII)
    private val MAGIC2 = "RVLT2".toByteArray(Charsets.US_ASCII)
    private const val ITERATIONS = 100_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val NONCE_LEN = 8
    private const val CHUNK_SIZE = 1 shl 20
    private const val MAX_CHUNK_SIZE = 8 shl 20
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val TAG_LEN = TAG_BITS / 8

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun intBytes(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()
    )

    private fun bytesInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun ivFor(nonceBase: ByteArray, index: Int): ByteArray {
        val iv = ByteArray(IV_LEN)
        System.arraycopy(nonceBase, 0, iv, 0, NONCE_LEN)
        iv[8] = (index ushr 24).toByte()
        iv[9] = (index ushr 16).toByte()
        iv[10] = (index ushr 8).toByte()
        iv[11] = index.toByte()
        return iv
    }

    fun encrypt(input: InputStream, output: OutputStream, password: CharArray) {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val nonceBase = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)
        output.write(MAGIC2)
        output.write(salt)
        output.write(nonceBase)
        output.write(intBytes(CHUNK_SIZE))
        val buf = ByteArray(CHUNK_SIZE)
        var index = 0
        var wroteAny = false
        while (true) {
            val n = readUpTo(input, buf)
            if (n <= 0) break
            wroteAny = true
            encryptChunk(key, nonceBase, index, buf, n, output)
            index++
            if (n < CHUNK_SIZE) break
        }
        if (!wroteAny) encryptChunk(key, nonceBase, 0, buf, 0, output)
        output.flush()
    }

    private fun encryptChunk(
        key: SecretKeySpec,
        nonceBase: ByteArray,
        index: Int,
        buf: ByteArray,
        n: Int,
        output: OutputStream
    ) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, ivFor(nonceBase, index)))
        cipher.updateAAD(MAGIC2)
        val out = cipher.doFinal(buf, 0, n)
        output.write(intBytes(out.size))
        output.write(out)
    }

    @Throws(WrongPasswordException::class)
    fun decrypt(input: InputStream, output: OutputStream, password: CharArray) {
        val magic = readFully(input, MAGIC.size)
        if (magic.size < MAGIC.size) throw WrongPasswordException()
        if (magic.contentEquals(MAGIC2)) {
            decryptV2(input, output, password)
            return
        }
        if (magic.contentEquals(MAGIC)) {
            decryptV1(input, output, password)
            return
        }
        throw WrongPasswordException()
    }

    private fun decryptV2(input: InputStream, output: OutputStream, password: CharArray) {
        val header = readFully(input, SALT_LEN + NONCE_LEN + 4)
        if (header.size < SALT_LEN + NONCE_LEN + 4) throw WrongPasswordException()
        val salt = header.copyOfRange(0, SALT_LEN)
        val nonceBase = header.copyOfRange(SALT_LEN, SALT_LEN + NONCE_LEN)
        val chunkSize = bytesInt(header, SALT_LEN + NONCE_LEN)
        if (chunkSize <= 0 || chunkSize > MAX_CHUNK_SIZE) throw WrongPasswordException()
        val key = deriveKey(password, salt)
        var index = 0
        try {
            while (true) {
                val lenBytes = readFully(input, 4)
                if (lenBytes.isEmpty()) break
                if (lenBytes.size < 4) throw WrongPasswordException()
                val len = bytesInt(lenBytes, 0)
                if (len < TAG_LEN || len > chunkSize + TAG_LEN) throw WrongPasswordException()
                val data = readFully(input, len)
                if (data.size < len) throw WrongPasswordException()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, ivFor(nonceBase, index)))
                cipher.updateAAD(MAGIC2)
                val plain = cipher.doFinal(data)
                output.write(plain)
                index++
            }
            output.flush()
        } catch (e: WrongPasswordException) {
            throw e
        } catch (t: Throwable) {
            throw WrongPasswordException()
        }
    }

    private fun decryptV1(input: InputStream, output: OutputStream, password: CharArray) {
        val header = readFully(input, SALT_LEN + IV_LEN)
        if (header.size < SALT_LEN + IV_LEN) throw WrongPasswordException()
        val salt = header.copyOfRange(0, SALT_LEN)
        val iv = header.copyOfRange(SALT_LEN, SALT_LEN + IV_LEN)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        val buf = ByteArray(64 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                val out = cipher.update(buf, 0, n)
                if (out != null && out.isNotEmpty()) output.write(out)
            }
            output.write(cipher.doFinal())
            output.flush()
        } catch (e: WrongPasswordException) {
            throw e
        } catch (t: Throwable) {
            throw WrongPasswordException()
        }
    }

    private fun readUpTo(input: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) break
            off += n
        }
        return off
    }

    private fun readFully(input: InputStream, len: Int): ByteArray {
        val out = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(out, off, len - off)
            if (n < 0) break
            off += n
        }
        return if (off == len) out else out.copyOf(off)
    }
}
