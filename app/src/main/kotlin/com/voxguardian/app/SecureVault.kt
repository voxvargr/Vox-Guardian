package com.voxguardian.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Authenticated encryption. A corrupt file is never silently replaced with defaults. */
class SecureVault(context: Context, keyNamespace: String = "voxguardian") {
    private val file = AtomicFile(File(context.noBackupFilesDir, "guardian.v1.enc"))
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val DATA_KEY = "$keyNamespace.history.v1"
    private val ID_KEY = "$keyNamespace.identifiers.v1"

    @Synchronized private fun key(alias: String, hmac: Boolean = false): SecretKey {
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val algorithm = if (hmac) KeyProperties.KEY_ALGORITHM_HMAC_SHA256 else KeyProperties.KEY_ALGORITHM_AES
        return KeyGenerator.getInstance(algorithm, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, if (hmac) KeyProperties.PURPOSE_SIGN else
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).apply {
                if (hmac) setDigests(KeyProperties.DIGEST_SHA256)
                else { setBlockModes(KeyProperties.BLOCK_MODE_GCM); setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE); setKeySize(256) }
            }.build())
        }.generateKey()
    }

    @Synchronized fun read(): String? {
        // openRead also recovers a legacy .bak after interrupted writes.
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val encrypted = file.openRead().use { input ->
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= MAX_BYTES + 29) { "Encrypted history exceeds the storage limit" }
                bytes.write(buffer, 0, count)
            }
            bytes.toByteArray()
        }
        val existing = keyStore.getKey(DATA_KEY, null) as? SecretKey
            ?: error("Encrypted history key is unavailable")
        return decrypt(encrypted, existing).toString(Charsets.UTF_8)
    }

    @Synchronized fun write(json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES) { "History exceeds the storage limit" }
        val encrypted = encrypt(bytes, key(DATA_KEY))
        val stream = file.startWrite()
        try { stream.write(encrypted); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }

    /** Correlation key, not proof of identity. Never expose the address in logs. */
    fun pseudonym(namespace: String, value: String): String = Mac.getInstance("HmacSHA256").apply {
        init(key(ID_KEY, true))
    }.doFinal("$namespace:${value.trim().lowercase(Locale.ROOT)}".toByteArray(Charsets.UTF_8)).take(12).joinToString("") { "%02x".format(it) }

    @Synchronized fun deleteAll() {
        file.delete()
        listOf(DATA_KEY, ID_KEY).forEach { if (keyStore.containsAlias(it)) keyStore.deleteEntry(it) }
    }

    companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
        private val AAD = "VoxGuardian-v1".toByteArray()

        private fun encrypt(bytes: ByteArray, key: SecretKey): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(AAD)
            return byteArrayOf(1) + cipher.iv + cipher.doFinal(bytes)
        }

        private fun decrypt(bytes: ByteArray, key: SecretKey): ByteArray {
            require(bytes.size in 29..(MAX_BYTES + 29) && bytes[0] == 1.toByte()) { "Invalid encrypted data" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(1, 13)))
            cipher.updateAAD(AAD)
            return cipher.doFinal(bytes, 13, bytes.size - 13)
        }

        fun encryptBackup(json: String, passphrase: CharArray): ByteArray {
            require(passphrase.size in 12..1024) { "Use a backup passphrase of 12 to 1024 characters" }
            val bytes = json.toByteArray(Charsets.UTF_8)
            require(bytes.size <= MAX_BYTES)
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            return "VGB1".toByteArray() + salt + encrypt(bytes, backupKey(passphrase, salt))
        }

        fun decryptBackup(bytes: ByteArray, passphrase: CharArray): String {
            require(passphrase.size in 12..1024) { "Invalid backup passphrase length" }
            require(bytes.size in 49..(MAX_BYTES + 49) && bytes.copyOfRange(0, 4).contentEquals("VGB1".toByteArray())) { "Invalid backup" }
            return decrypt(bytes.copyOfRange(20, bytes.size), backupKey(passphrase, bytes.copyOfRange(4, 20))).toString(Charsets.UTF_8)
        }

        private fun backupKey(passphrase: CharArray, salt: ByteArray): SecretKey {
            val spec = PBEKeySpec(passphrase, salt, 310_000, 256)
            return try { SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") }
            finally { spec.clearPassword() }
        }
    }
}
