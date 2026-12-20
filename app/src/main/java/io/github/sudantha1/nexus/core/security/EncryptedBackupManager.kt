package io.github.sudantha1.nexus.core.security

import android.content.ContentResolver
import android.net.Uri
import io.github.sudantha1.nexus.core.model.BackupPayload
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = FORMAT_ID,
    val version: Int = 1,
    val kdf: String = "PBKDF2WithHmacSHA256",
    val iterations: Int = PBKDF2_ITERATIONS,
    val saltBase64: String,
    val ivBase64: String,
    val cipherTextBase64: String,
) {
    companion object {
        const val FORMAT_ID = "nexus.encrypted.backup"
        const val PBKDF2_ITERATIONS = 120_000
    }
}

/**
 * AES-256-GCM encrypted JSON backup/restore manager with PBKDF2-HMAC-SHA256 key derivation
 * and crash-proof atomic file swap + read-back authentication verification.
 * Uses Kotlin stdlib Base64 for full minSdk 24+ and JVM compatibility.
 */
@OptIn(ExperimentalEncodingApi::class)
object EncryptedBackupManager {

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val KEY_BITS = 256

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val secureRandom = SecureRandom()

    fun encryptPayloadToJson(payload: BackupPayload, passphrase: String): String {
        require(passphrase.length >= 6) {
            "Backup passphrase must be at least 6 characters."
        }
        val plainBytes = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)

        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)
        val secretKey = deriveKey(passphrase, salt, EncryptedBackupEnvelope.PBKDF2_ITERATIONS)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("${EncryptedBackupEnvelope.FORMAT_ID}:v1".toByteArray(StandardCharsets.UTF_8))
        val cipherBytes = cipher.doFinal(plainBytes)

        val envelope = EncryptedBackupEnvelope(
            saltBase64 = Base64.Default.encode(salt),
            ivBase64 = Base64.Default.encode(iv),
            cipherTextBase64 = Base64.Default.encode(cipherBytes),
        )
        return json.encodeToString(envelope)
    }

    @Throws(GeneralSecurityException::class)
    fun decryptJsonToPayload(encryptedEnvelopeJson: String, passphrase: String): BackupPayload {
        require(passphrase.isNotEmpty()) { "Passphrase is required." }
        val envelope = try {
            json.decodeFromString<EncryptedBackupEnvelope>(encryptedEnvelopeJson)
        } catch (e: Exception) {
            throw GeneralSecurityException("Invalid Nexus backup file format.", e)
        }

        if (envelope.format != EncryptedBackupEnvelope.FORMAT_ID || envelope.version != 1) {
            throw GeneralSecurityException("Unsupported backup version: ${envelope.format} v${envelope.version}")
        }
        if (envelope.iterations !in 10_000..1_000_000) {
            throw GeneralSecurityException("Invalid KDF iteration parameter.")
        }

        val salt = try {
            Base64.Default.decode(envelope.saltBase64)
        } catch (e: Exception) {
            throw GeneralSecurityException("Corrupted backup salt.", e)
        }
        val iv = try {
            Base64.Default.decode(envelope.ivBase64)
        } catch (e: Exception) {
            throw GeneralSecurityException("Corrupted backup IV.", e)
        }
        val cipherBytes = try {
            Base64.Default.decode(envelope.cipherTextBase64)
        } catch (e: Exception) {
            throw GeneralSecurityException("Corrupted backup ciphertext.", e)
        }

        val secretKey = deriveKey(passphrase, salt, envelope.iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("${envelope.format}:v${envelope.version}".toByteArray(StandardCharsets.UTF_8))

        val plainBytes = cipher.doFinal(cipherBytes)
        return json.decodeFromString<BackupPayload>(plainBytes.toString(StandardCharsets.UTF_8))
    }

    @Throws(IOException::class, GeneralSecurityException::class)
    fun exportToLocalFileAtomically(
        targetFile: File,
        payload: BackupPayload,
        passphrase: String,
    ) {
        val encryptedJson = encryptPayloadToJson(payload, passphrase)
        decryptJsonToPayload(encryptedJson, passphrase)
        AtomicFileStore.writeTextAtomically(targetFile, encryptedJson)

        val onDisk = AtomicFileStore.readTextOrNull(targetFile)
            ?: throw IOException("Backup verification failed: file unreadable after write.")
        decryptJsonToPayload(onDisk, passphrase)
    }

    @Throws(IOException::class, GeneralSecurityException::class)
    fun exportToSafUriAtomically(
        contentResolver: ContentResolver,
        stagingDir: File,
        destinationUri: Uri,
        payload: BackupPayload,
        passphrase: String,
    ) {
        val stagedFile = File(stagingDir, "nexus_staged_backup.enc.json")
        exportToLocalFileAtomically(stagedFile, payload, passphrase)
        val verifiedBytes = AtomicFileStore.readBytesOrNull(stagedFile)
            ?: throw IOException("Staged backup missing.")

        contentResolver.openFileDescriptor(destinationUri, "wt")?.use { pfd ->
            FileOutputStream(pfd.fileDescriptor).use { fos ->
                fos.write(verifiedBytes)
                fos.flush()
                pfd.fileDescriptor.sync()
            }
        } ?: throw IOException("Unable to open destination file descriptor.")
    }

    @Throws(IOException::class, GeneralSecurityException::class)
    fun importFromSafUri(
        contentResolver: ContentResolver,
        sourceUri: Uri,
        passphrase: String,
    ): BackupPayload {
        val content = contentResolver.openInputStream(sourceUri)?.use { stream ->
            val bytes = stream.readBytes()
            if (bytes.size > 16 * 1024 * 1024) {
                throw IOException("Backup file exceeds maximum safe size (16 MB).")
            }
            bytes.toString(StandardCharsets.UTF_8)
        } ?: throw IOException("Unable to open backup file.")
        return decryptJsonToPayload(content, passphrase)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
