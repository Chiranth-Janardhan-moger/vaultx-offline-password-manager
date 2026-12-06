package com.chiranth7.vaultx.core

import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object VaultCrypto {
    private val secureRandom = SecureRandom()
    private val HEX_ARRAY = "0123456789abcdef".toCharArray()

    const val DEFAULT_PBKDF2_ITERATIONS = 600_000
    const val LEGACY_PBKDF2_ITERATIONS = 1_000
    const val LEGACY_BACKUP_PBKDF2_ITERATIONS = 100_000
    const val BACKUP_HMAC_ITERATIONS = 600_000
    const val LEGACY_BACKUP_HMAC_ITERATIONS = 10_000
    private const val GCM_V2_PREFIX = "gcm:v2:"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    fun getRandomBytes(count: Int): ByteArray {
        val bytes = ByteArray(count.coerceAtLeast(0))
        if (bytes.isNotEmpty()) {
            secureRandom.nextBytes(bytes)
        }
        return bytes
    }

    fun getRandomHex(byteCount: Int): String = bytesToHex(getRandomBytes(byteCount))

    fun randomInt(bound: Int): Int {
        require(bound > 0) { "Bound must be positive" }
        return secureRandom.nextInt(bound)
    }

    fun sha256Hex(input: String): String {
        val inputBytes = input.toByteArray(StandardCharsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(inputBytes)
        return try {
            bytesToHex(digest)
        } finally {
            inputBytes.fill(0)
            digest.fill(0)
        }
    }

    fun hmacSha256Hex(message: String, keyHex: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keyBytes = hexToBytes(keyHex)
        val msgBytes = message.toByteArray(StandardCharsets.UTF_8)
        val result = try {
            mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
            mac.doFinal(msgBytes)
        } finally {
            keyBytes.fill(0)
            msgBytes.fill(0)
        }
        return try {
            bytesToHex(result)
        } finally {
            result.fill(0)
        }
    }

    fun hmacSha1(keyBytes: ByteArray, msgBytes: ByteArray): ByteArray =
        hmac("HmacSHA1", keyBytes, msgBytes)

    fun hmac(jceAlgorithm: String, keyBytes: ByteArray, msgBytes: ByteArray): ByteArray {
        val mac = Mac.getInstance(jceAlgorithm)
        mac.init(SecretKeySpec(keyBytes, jceAlgorithm))
        return mac.doFinal(msgBytes)
    }

    fun pbkdf2(
        password: String,
        saltHex: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        keyLengthBits: Int = 256,
        algorithm: String = if (iterations == LEGACY_PBKDF2_ITERATIONS) "sha1" else "sha256"
    ): String {
        val saltBytes = hexToBytes(saltHex)
        val algo = when {
            algorithm.equals("sha1", ignoreCase = true) -> "PBKDF2WithHmacSHA1"
            algorithm.equals("sha512", ignoreCase = true) -> "PBKDF2WithHmacSHA512"
            else -> "PBKDF2WithHmacSHA256"
        }
        val passwordChars = password.toCharArray()
        val spec = PBEKeySpec(passwordChars, saltBytes, iterations, keyLengthBits)
        return try {
            val skf = SecretKeyFactory.getInstance(algo)
            val keyBytes = skf.generateSecret(spec).encoded
            try {
                bytesToHex(keyBytes)
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
            passwordChars.fill('\u0000')
            saltBytes.fill(0)
        }
    }

    fun hashPassword(password: String, saltHex: String?): String {
        if (saltHex.isNullOrEmpty()) {
            return sha256Hex(password)
        }
        return pbkdf2(password, saltHex, DEFAULT_PBKDF2_ITERATIONS, 256, "sha256")
    }

    fun isAesGcmPayload(payload: String): Boolean = payload.startsWith(GCM_V2_PREFIX)

    /**
     * Encrypts UTF-8 plaintext using AES-256-GCM (12-byte random IV, 128-bit auth tag):
     * `gcm:v2:<24-char-ivHex>:<base64CiphertextAndTag>`
     */
    fun encryptAesGcmWithKeyHex(plaintext: String, keyHex: String): String {
        val keyBytes = hexToBytes(keyHex)
        val ivBytes = getRandomBytes(GCM_IV_BYTES)
        val plaintextBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, ivBytes))
            val encryptedBytes = cipher.doFinal(plaintextBytes)
            val ivHex = bytesToHex(ivBytes)
            val base64 = base64EncodeNoWrap(encryptedBytes)
            "$GCM_V2_PREFIX$ivHex:$base64"
        } finally {
            keyBytes.fill(0)
            ivBytes.fill(0)
            plaintextBytes.fill(0)
        }
    }

    /**
     * Decrypts an authenticated AES-256-GCM payload created by [encryptAesGcmWithKeyHex].
     */
    fun decryptAesGcmWithKeyHex(payload: String, keyHex: String): String {
        if (!isAesGcmPayload(payload)) {
            throw IllegalStateException("Invalid AES-GCM payload header")
        }
        val body = payload.removePrefix(GCM_V2_PREFIX)
        val colonIndex = body.indexOf(':')
        if (colonIndex <= 0) {
            throw IllegalStateException("Malformed AES-GCM payload")
        }
        val ivHex = body.substring(0, colonIndex)
        val b64 = body.substring(colonIndex + 1)
        val keyBytes = hexToBytes(keyHex)
        val ivBytes = hexToBytes(ivHex)
        var decryptedBytes: ByteArray? = null
        return try {
            require(ivBytes.size == GCM_IV_BYTES) { "Invalid GCM IV length" }
            val cipherBytes = base64Decode(b64)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, ivBytes))
            decryptedBytes = cipher.doFinal(cipherBytes)
            String(decryptedBytes, StandardCharsets.UTF_8)
        } catch (e: Exception) {
            throw IllegalStateException("Vault integrity verification failed - incorrect key or tampered data", e)
        } finally {
            keyBytes.fill(0)
            ivBytes.fill(0)
            decryptedBytes?.fill(0)
        }
    }

    /**
     * Encrypts UTF-8 plaintext using AES-256-CBC with PKCS7 padding matching CryptoJS format:
     * `<32-char-ivHex>:<base64Ciphertext>`
     */
    fun encryptAesCbcWithKeyHex(plaintext: String, keyHex: String): String {
        val keyBytes = hexToBytes(keyHex)
        val ivBytes = getRandomBytes(16)
        val plaintextBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
            val encryptedBytes = cipher.doFinal(plaintextBytes)
            val ivHex = bytesToHex(ivBytes)
            val base64 = base64EncodeNoWrap(encryptedBytes)
            "$ivHex:$base64"
        } finally {
            keyBytes.fill(0)
            ivBytes.fill(0)
            plaintextBytes.fill(0)
        }
    }

    /**
     * Decrypts CryptoJS modern (`ivHex:base64`) or legacy OpenSSL (`Salted__` EVP_BytesToKey) ciphertext.
     */
    fun decryptAesCbcWithSecretOrKeyHex(ciphertext: String, keyHexOrPassphrase: String): String {
        return try {
            if (ciphertext.contains(":")) {
                val colonIndex = ciphertext.indexOf(':')
                val ivHex = ciphertext.substring(0, colonIndex)
                val actualCiphertext = ciphertext.substring(colonIndex + 1)
                val keyBytes = hexToBytes(keyHexOrPassphrase)
                val ivBytes = hexToBytes(ivHex)
                var decryptedBytes: ByteArray? = null
                try {
                    val cipherBytes = base64Decode(actualCiphertext)
                    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
                    decryptedBytes = cipher.doFinal(cipherBytes)
                    val result = String(decryptedBytes, StandardCharsets.UTF_8)
                    if (result.isEmpty()) {
                        throw IllegalStateException("Decryption failed - invalid key or padding")
                    }
                    result
                } finally {
                    keyBytes.fill(0)
                    ivBytes.fill(0)
                    decryptedBytes?.fill(0)
                }
            } else {
                decryptOpenSslEvp(ciphertext, keyHexOrPassphrase)
            }
        } catch (e: Exception) {
            throw IllegalStateException("Unable to decrypt data - incorrect key or corrupted data", e)
        }
    }

    private fun decryptOpenSslEvp(base64Ciphertext: String, passphrase: String): String {
        val raw = base64Decode(base64Ciphertext)
        require(raw.size >= 16) { "Invalid legacy ciphertext" }
        val header = String(raw, 0, 8, StandardCharsets.US_ASCII)
        val passBytes = passphrase.toByteArray(StandardCharsets.UTF_8)

        val salt: ByteArray
        val cipherData: ByteArray
        if (header == "Salted__") {
            salt = raw.copyOfRange(8, 16)
            cipherData = raw.copyOfRange(16, raw.size)
        } else {
            salt = ByteArray(0)
            cipherData = raw
        }

        // OpenSSL EVP_BytesToKey with MD5 (key = 32 bytes, iv = 16 bytes) matching CryptoJS.AES.decrypt
        val md5 = MessageDigest.getInstance("MD5")
        val keyAndIv = ByteArray(48)
        var offset = 0
        var prevDigest = ByteArray(0)
        while (offset < 48) {
            md5.reset()
            if (prevDigest.isNotEmpty()) md5.update(prevDigest)
            md5.update(passBytes)
            if (salt.isNotEmpty()) md5.update(salt)
            val nextDigest = md5.digest()
            prevDigest.fill(0)
            prevDigest = nextDigest
            val copyLen = minOf(prevDigest.size, 48 - offset)
            System.arraycopy(prevDigest, 0, keyAndIv, offset, copyLen)
            offset += copyLen
        }
        prevDigest.fill(0)
        val keyBytes = keyAndIv.copyOfRange(0, 32)
        val ivBytes = keyAndIv.copyOfRange(32, 48)
        var decryptedBytes: ByteArray? = null
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
            decryptedBytes = cipher.doFinal(cipherData)
            val result = String(decryptedBytes, StandardCharsets.UTF_8)
            if (result.isEmpty()) throw IllegalStateException("Decryption failed - empty result")
            result
        } finally {
            keyAndIv.fill(0)
            keyBytes.fill(0)
            ivBytes.fill(0)
            passBytes.fill(0)
            salt.fill(0)
            cipherData.fill(0)
            raw.fill(0)
            decryptedBytes?.fill(0)
        }
    }

    fun aesWrap(plaintextHex: String, derivedKeyHex: String): String =
        encryptAesGcmWithKeyHex(plaintextHex, derivedKeyHex)

    fun aesUnwrap(ciphertext: String, derivedKeyHex: String): String {
        val decrypted = if (isAesGcmPayload(ciphertext)) {
            decryptAesGcmWithKeyHex(ciphertext, derivedKeyHex).trim()
        } else {
            decryptAesCbcWithSecretOrKeyHex(ciphertext, derivedKeyHex).trim()
        }
        if (!HEX_WRAP_REGEX.matches(decrypted)) {
            throw IllegalStateException("Decryption failed - invalid key or padding")
        }
        return decrypted
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = if (hex.length % 2 != 0) "0$hex" else hex
        val len = clean.length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            val hi = Character.digit(clean[i], 16)
            val lo = Character.digit(clean[i + 1], 16)
            require(hi >= 0 && lo >= 0) { "Invalid hex string" }
            out[i / 2] = ((hi shl 4) + lo).toByte()
            i += 2
        }
        return out
    }

    fun bytesToHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_ARRAY[v ushr 4]
            chars[i * 2 + 1] = HEX_ARRAY[v and 0x0F]
        }
        return try {
            String(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    // Works in both Android runtime (API 24+) and pure JVM unit tests (when android.util.Base64 stubs return null)
    internal fun base64EncodeNoWrap(bytes: ByteArray): String {
        return try {
            Base64.encodeToString(bytes, Base64.NO_WRAP) ?: pureBase64Encode(bytes)
        } catch (_: Throwable) {
            pureBase64Encode(bytes)
        }
    }

    internal fun base64Decode(text: String): ByteArray {
        val trimmed = text.trim()
        return try {
            Base64.decode(trimmed, Base64.DEFAULT) ?: pureBase64Decode(trimmed)
        } catch (_: Throwable) {
            pureBase64Decode(trimmed)
        }
    }

    private fun pureBase64Encode(data: ByteArray): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val has1 = i + 1 < data.size
            val has2 = i + 2 < data.size
            val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0
            sb.append(B64_ALPHABET[b0 ushr 2])
            sb.append(B64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            sb.append(if (has1) B64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            sb.append(if (has2) B64_ALPHABET[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    private fun pureBase64Decode(input: String): ByteArray {
        val clean = input.filter { !it.isWhitespace() && it != '=' }
        val out = ArrayList<Byte>(clean.length * 3 / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            val idx = B64_ALPHABET.indexOf(ch)
            require(idx >= 0) { "Invalid Base64 char: $ch" }
            buffer = (buffer shl 6) or idx
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer ushr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    private val HEX_WRAP_REGEX = Regex("^[0-9a-fA-F]{32,}$")
}
