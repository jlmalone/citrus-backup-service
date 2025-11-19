package com.citrus.backup.encryption

import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.*

class EncryptionServiceTest {

    private val encryptionKey = "test-encryption-key-12345678"
    private val service = EncryptionService(encryptionKey)

    @Test
    fun `encrypt produces different output for same input due to random IV`() {
        val data = "Hello, World!".toByteArray()
        val input1 = ByteArrayInputStream(data)
        val input2 = ByteArrayInputStream(data)

        val encrypted1 = service.encrypt(input1).readBytes()
        val encrypted2 = service.encrypt(input2).readBytes()

        // Different outputs due to random IV
        assertFalse(encrypted1.contentEquals(encrypted2))

        // But both should start with different 12-byte IVs
        assertEquals(12, encrypted1.take(12).size)
        assertEquals(12, encrypted2.take(12).size)
        assertFalse(encrypted1.take(12).contentEquals(encrypted2.take(12)))
    }

    @Test
    fun `decrypt reverses encryption correctly`() {
        val originalData = "Hello, World! This is a test message.".toByteArray()
        val input = ByteArrayInputStream(originalData)

        val encrypted = service.encrypt(input)
        val decrypted = service.decrypt(encrypted).readBytes()

        assertContentEquals(originalData, decrypted)
    }

    @Test
    fun `encrypted data starts with 12-byte IV`() {
        val data = "Test data".toByteArray()
        val encrypted = service.encrypt(ByteArrayInputStream(data)).readBytes()

        // IV is 12 bytes for GCM mode
        assertTrue(encrypted.size > 12)

        // Verify we can extract IV
        val iv = encrypted.take(12).toByteArray()
        assertEquals(12, iv.size)
    }

    @Test
    fun `decryption fails with wrong key`() {
        val originalData = "Secret message".toByteArray()
        val encrypted = service.encrypt(ByteArrayInputStream(originalData))

        val wrongKeyService = EncryptionService("wrong-key-different-key-567")

        assertFailsWith<Exception> {
            wrongKeyService.decrypt(encrypted).readBytes()
        }
    }

    @Test
    fun `decryption fails with corrupted data`() {
        val originalData = "Test message".toByteArray()
        val encrypted = service.encrypt(ByteArrayInputStream(originalData)).readBytes()

        // Corrupt the encrypted data (skip IV)
        encrypted[20] = (encrypted[20] + 1).toByte()

        assertFailsWith<Exception> {
            service.decrypt(ByteArrayInputStream(encrypted)).readBytes()
        }
    }

    @Test
    fun `decryption fails with missing IV`() {
        val shortData = ByteArray(5) // Less than 12 bytes

        assertFailsWith<Exception> {
            service.decrypt(ByteArrayInputStream(shortData)).readBytes()
        }
    }

    @Test
    fun `checksum calculation is deterministic`() {
        val data = "Consistent data".toByteArray()

        val checksum1 = service.calculateChecksum(ByteArrayInputStream(data))
        val checksum2 = service.calculateChecksum(ByteArrayInputStream(data))

        assertEquals(checksum1, checksum2)
        assertEquals(64, checksum1.length) // SHA-256 hex string is 64 characters
    }

    @Test
    fun `checksum verification passes for matching data`() {
        val data = "Test data for checksum".toByteArray()
        val checksum = service.calculateChecksum(ByteArrayInputStream(data))

        val isValid = service.verifyChecksum(ByteArrayInputStream(data), checksum)

        assertTrue(isValid)
    }

    @Test
    fun `checksum verification fails for modified data`() {
        val originalData = "Original data".toByteArray()
        val checksum = service.calculateChecksum(ByteArrayInputStream(originalData))

        val modifiedData = "Modified data".toByteArray()
        val isValid = service.verifyChecksum(ByteArrayInputStream(modifiedData), checksum)

        assertFalse(isValid)
    }

    @Test
    fun `handles empty input streams`() {
        val emptyData = ByteArray(0)
        val encrypted = service.encrypt(ByteArrayInputStream(emptyData))

        // Should still have IV even with empty data
        val encryptedBytes = encrypted.readBytes()
        assertTrue(encryptedBytes.size >= 12)

        val decrypted = service.decrypt(ByteArrayInputStream(encryptedBytes))
        assertContentEquals(emptyData, decrypted.readBytes())
    }

    @Test
    fun `checksum for empty data`() {
        val emptyData = ByteArray(0)
        val checksum = service.calculateChecksum(ByteArrayInputStream(emptyData))

        assertNotNull(checksum)
        assertEquals(64, checksum.length)

        // Empty data checksum should be deterministic
        val checksum2 = service.calculateChecksum(ByteArrayInputStream(emptyData))
        assertEquals(checksum, checksum2)
    }

    @Test
    fun `handles large data encryption and decryption`() {
        // Create 1MB of data
        val largeData = ByteArray(1024 * 1024) { it.toByte() }

        val encrypted = service.encrypt(ByteArrayInputStream(largeData))
        val decrypted = service.decrypt(encrypted).readBytes()

        assertContentEquals(largeData, decrypted)
    }

    @Test
    fun `checksum handles large data`() {
        val largeData = ByteArray(1024 * 1024) { it.toByte() }

        val checksum = service.calculateChecksum(ByteArrayInputStream(largeData))

        assertNotNull(checksum)
        assertEquals(64, checksum.length)

        val isValid = service.verifyChecksum(ByteArrayInputStream(largeData), checksum)
        assertTrue(isValid)
    }

    @Test
    fun `different keys produce different encrypted output`() {
        val data = "Sensitive data".toByteArray()

        val service1 = EncryptionService("key-one-123456789012345")
        val service2 = EncryptionService("key-two-123456789012345")

        val encrypted1 = service1.encrypt(ByteArrayInputStream(data)).readBytes()
        val encrypted2 = service2.encrypt(ByteArrayInputStream(data)).readBytes()

        // Different keys should produce different output (even accounting for IV differences)
        assertFalse(encrypted1.contentEquals(encrypted2))
    }

    @Test
    fun `encryption produces output larger than input due to IV and tag`() {
        val data = "Short".toByteArray()
        val encrypted = service.encrypt(ByteArrayInputStream(data)).readBytes()

        // IV (12 bytes) + data + GCM tag (16 bytes)
        assertTrue(encrypted.size >= data.size + 12 + 16)
    }
}
