package com.citrus.backup.encryption

import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Service for encrypting and decrypting data at rest
 * Uses AES-256-GCM for encryption
 */
class EncryptionService(
    private val encryptionKey: String
) {
    private val logger = LoggerFactory.getLogger(EncryptionService::class.java)
    private val secretKey: SecretKey
    private val secureRandom = SecureRandom()

    companion object {
        private const val ALGORITHM = "AES"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH = 128
        private const val GCM_IV_LENGTH = 12

        init {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    init {
        // Derive a 256-bit key from the provided encryption key
        val keyBytes = MessageDigest.getInstance("SHA-256")
            .digest(encryptionKey.toByteArray())
        secretKey = SecretKeySpec(keyBytes, ALGORITHM)
    }

    /**
     * Encrypt an input stream
     * Returns encrypted data with IV prepended
     */
    fun encrypt(data: InputStream): InputStream {
        return try {
            val bytes = data.readBytes()
            val iv = ByteArray(GCM_IV_LENGTH)
            secureRandom.nextBytes(iv)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)

            val encryptedBytes = cipher.doFinal(bytes)

            // Prepend IV to encrypted data
            val output = ByteArrayOutputStream()
            output.write(iv)
            output.write(encryptedBytes)

            ByteArrayInputStream(output.toByteArray())
        } catch (e: Exception) {
            logger.error("Encryption failed", e)
            throw EncryptionException("Failed to encrypt data", e)
        }
    }

    /**
     * Decrypt an input stream
     * Expects IV to be prepended to the encrypted data
     */
    fun decrypt(encryptedData: InputStream): InputStream {
        return try {
            val allBytes = encryptedData.readBytes()

            // Extract IV from the beginning
            val iv = allBytes.sliceArray(0 until GCM_IV_LENGTH)
            val encryptedBytes = allBytes.sliceArray(GCM_IV_LENGTH until allBytes.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

            val decryptedBytes = cipher.doFinal(encryptedBytes)
            ByteArrayInputStream(decryptedBytes)
        } catch (e: Exception) {
            logger.error("Decryption failed", e)
            throw EncryptionException("Failed to decrypt data", e)
        }
    }

    /**
     * Calculate checksum of data
     */
    fun calculateChecksum(data: InputStream): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            var read: Int

            while (data.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }

            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            logger.error("Checksum calculation failed", e)
            throw EncryptionException("Failed to calculate checksum", e)
        }
    }

    /**
     * Verify checksum of data
     */
    fun verifyChecksum(data: InputStream, expectedChecksum: String): Boolean {
        val actualChecksum = calculateChecksum(data)
        return actualChecksum.equals(expectedChecksum, ignoreCase = true)
    }
}

/**
 * Custom exception for encryption errors
 */
class EncryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)
