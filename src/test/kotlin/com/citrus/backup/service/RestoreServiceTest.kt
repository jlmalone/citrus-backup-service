package com.citrus.backup.service

import com.citrus.backup.domain.*
import com.citrus.backup.encryption.EncryptionService
import com.citrus.backup.storage.StorageProvider
import io.mockk.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.test.*

class RestoreServiceTest {

    private lateinit var storageProvider: StorageProvider
    private lateinit var encryptionService: EncryptionService
    private lateinit var backupService: BackupService
    private lateinit var restoreService: RestoreService
    private lateinit var tempDir: File

    @Before
    fun setup() {
        storageProvider = mockk(relaxed = true)
        encryptionService = mockk(relaxed = true)
        backupService = mockk(relaxed = true)

        restoreService = RestoreService(storageProvider, encryptionService, backupService)

        tempDir = createTempDir("restore-test")
    }

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
        clearAllMocks()
    }

    @Test
    fun `restore creates new file successfully`() = runBlocking {
        val backupId = "backup-123"
        val destinationPath = File(tempDir, "restored.txt").absolutePath
        val originalData = "Test file content".toByteArray()
        val checksum = "abc123"

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(originalData)
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restore(backupId, destinationPath, ConflictResolution.OVERWRITE)

        assertNotNull(result)
        assertTrue(result.success)
        assertEquals(destinationPath, result.restoredPath)

        val restoredFile = File(destinationPath)
        assertTrue(restoredFile.exists())
        assertContentEquals(originalData, restoredFile.readBytes())

        coVerify { storageProvider.download("backups/${metadata.sourceId}/$backupId.dat") }
        verify { encryptionService.calculateChecksum(any()) }
    }

    @Test
    fun `restore decrypts encrypted backup`() = runBlocking {
        val backupId = "encrypted-backup"
        val destinationPath = File(tempDir, "decrypted.txt").absolutePath
        val encryptedData = "encrypted-data".toByteArray()
        val decryptedData = "decrypted-data".toByteArray()
        val checksum = "checksum123"

        val metadata = createTestMetadata(backupId, encrypted = true, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(encryptedData)
        every { encryptionService.decrypt(any()) } returns ByteArrayInputStream(decryptedData)
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restore(backupId, destinationPath)

        assertNotNull(result)
        assertTrue(result.success)

        verify { encryptionService.decrypt(any()) }

        val restoredFile = File(destinationPath)
        assertContentEquals(decryptedData, restoredFile.readBytes())
    }

    @Test
    fun `restore with OVERWRITE replaces existing file`() = runBlocking {
        val backupId = "backup-overwrite"
        val destinationPath = File(tempDir, "existing.txt").absolutePath
        val newData = "New content".toByteArray()
        val checksum = "new-checksum"

        // Create existing file
        File(destinationPath).writeText("Old content")

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(newData)
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restore(backupId, destinationPath, ConflictResolution.OVERWRITE)

        assertNotNull(result)
        assertTrue(result.success)

        val restoredFile = File(destinationPath)
        assertContentEquals(newData, restoredFile.readBytes())
    }

    @Test
    fun `restore with KEEP_EXISTING skips restore`() = runBlocking {
        val backupId = "backup-keep"
        val destinationPath = File(tempDir, "keep-existing.txt").absolutePath
        val existingData = "Existing content".toByteArray()
        val newData = "New content".toByteArray()

        // Create existing file
        File(destinationPath).writeBytes(existingData)

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(newData)

        val result = restoreService.restore(backupId, destinationPath, ConflictResolution.KEEP_EXISTING)

        assertNotNull(result)
        assertTrue(result.success)
        assertEquals(destinationPath, result.restoredPath)

        // File should still have original content
        val file = File(destinationPath)
        assertContentEquals(existingData, file.readBytes())

        // Download should not be called since we kept existing
        coVerify(exactly = 0) { storageProvider.download(any()) }
    }

    @Test
    fun `restore with RENAME_NEW creates unique filename`() = runBlocking {
        val backupId = "backup-rename"
        val destinationPath = File(tempDir, "file.txt").absolutePath
        val existingData = "Existing".toByteArray()
        val newData = "New content".toByteArray()
        val checksum = "checksum"

        // Create existing file
        File(destinationPath).writeBytes(existingData)

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(newData)
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restore(backupId, destinationPath, ConflictResolution.RENAME_NEW)

        assertNotNull(result)
        assertTrue(result.success)
        assertNotEquals(destinationPath, result.restoredPath)

        // Original file unchanged
        assertContentEquals(existingData, File(destinationPath).readBytes())

        // New file created with different name
        val newFile = File(result.restoredPath)
        assertTrue(newFile.exists())
        assertContentEquals(newData, newFile.readBytes())
        assertTrue(result.restoredPath.contains("file_1.txt"))
    }

    @Test
    fun `restore with RENAME_NEW increments counter for multiple conflicts`() = runBlocking {
        val backupId = "backup-multi-rename"
        val basePath = File(tempDir, "multi.txt").absolutePath
        val checksum = "checksum"

        // Create existing files
        File(basePath).writeText("Original")
        File(tempDir, "multi_1.txt").writeText("First copy")

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream("New".toByteArray())
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restore(backupId, basePath, ConflictResolution.RENAME_NEW)

        assertNotNull(result)
        assertTrue(result.restoredPath.contains("multi_2.txt"))
    }

    @Test
    fun `restore fails when backup not found`() = runBlocking {
        val backupId = "nonexistent"
        val destinationPath = File(tempDir, "nowhere.txt").absolutePath

        coEvery { backupService.getBackupMetadata(backupId) } returns null

        val result = restoreService.restore(backupId, destinationPath)

        assertNull(result)

        coVerify(exactly = 0) { storageProvider.download(any()) }
    }

    @Test
    fun `restore verifies checksum and deletes file on mismatch`() = runBlocking {
        val backupId = "backup-bad-checksum"
        val destinationPath = File(tempDir, "bad-checksum.txt").absolutePath
        val data = "Data".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = "expected-checksum")

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(data)
        every { encryptionService.calculateChecksum(any()) } returns "different-checksum"

        val result = restoreService.restore(backupId, destinationPath)

        assertNotNull(result)
        assertFalse(result.success)
        assertTrue(result.message.contains("Checksum verification failed"))

        // File should be deleted
        assertFalse(File(destinationPath).exists())
    }

    @Test
    fun `restore creates parent directories if missing`() = runBlocking {
        val backupId = "backup-nested"
        val destinationPath = File(tempDir, "deep/nested/path/file.txt").absolutePath
        val data = "Content".toByteArray()
        val checksum = "checksum"

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(data)
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restore(backupId, destinationPath)

        assertNotNull(result)
        assertTrue(result.success)

        val file = File(destinationPath)
        assertTrue(file.exists())
        assertTrue(file.parentFile.exists())
    }

    @Test
    fun `verifyRestore returns true for matching checksum`() = runBlocking {
        val backupId = "backup-verify"
        val restoredPath = File(tempDir, "verify.txt").absolutePath
        val checksum = "correct-checksum"

        File(restoredPath).writeText("Content")

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.verifyRestore(backupId, restoredPath)

        assertTrue(result)
    }

    @Test
    fun `verifyRestore returns false for mismatched checksum`() = runBlocking {
        val backupId = "backup-verify-fail"
        val restoredPath = File(tempDir, "verify-fail.txt").absolutePath

        File(restoredPath).writeText("Content")

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = "expected")

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        every { encryptionService.calculateChecksum(any()) } returns "actual"

        val result = restoreService.verifyRestore(backupId, restoredPath)

        assertFalse(result)
    }

    @Test
    fun `verifyRestore returns false when file does not exist`() = runBlocking {
        val backupId = "backup-no-file"
        val restoredPath = File(tempDir, "nonexistent.txt").absolutePath

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata

        val result = restoreService.verifyRestore(backupId, restoredPath)

        assertFalse(result)
    }

    @Test
    fun `verifyRestore returns false when backup metadata not found`() = runBlocking {
        val backupId = "no-metadata"
        val restoredPath = File(tempDir, "file.txt").absolutePath

        File(restoredPath).writeText("Content")

        coEvery { backupService.getBackupMetadata(backupId) } returns null

        val result = restoreService.verifyRestore(backupId, restoredPath)

        assertFalse(result)
    }

    @Test
    fun `restore handles storage download failure`() = runBlocking {
        val backupId = "backup-download-fail"
        val destinationPath = File(tempDir, "fail.txt").absolutePath

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } throws Exception("Download failed")

        assertFailsWith<Exception> {
            restoreService.restore(backupId, destinationPath)
        }
    }

    @Test
    fun `restoreToVersion restores specific version`() = runBlocking {
        val backupId = "backup-version"
        val versionNumber = 2
        val destinationPath = File(tempDir, "versioned.txt").absolutePath
        val data = "Version 2 content".toByteArray()
        val checksum = "v2-checksum"

        val version = BackupVersion(
            versionId = "version-2",
            backupId = backupId,
            version = versionNumber,
            timestamp = java.time.Instant.now(),
            changes = emptyList()
        )

        val metadata = createTestMetadata(backupId, encrypted = false, checksum = checksum, version = versionNumber)

        coEvery { backupService.versionHistoryService.getVersion(backupId, versionNumber) } returns version
        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(data)
        every { encryptionService.calculateChecksum(any()) } returns checksum

        val result = restoreService.restoreToVersion(backupId, versionNumber, destinationPath)

        assertNotNull(result)
        assertTrue(result.success)

        coVerify { backupService.versionHistoryService.getVersion(backupId, versionNumber) }
    }

    private fun createTestMetadata(
        backupId: String,
        encrypted: Boolean = false,
        checksum: String = "default-checksum",
        version: Int = 1
    ) = BackupMetadata(
        backupId = backupId,
        sourceId = "test-source",
        sourcePath = "/test/source/path",
        timestamp = java.time.Instant.now(),
        size = 1024,
        checksum = checksum,
        encrypted = encrypted,
        version = version,
        type = BackupType.FULL,
        tags = emptyMap()
    )
}
