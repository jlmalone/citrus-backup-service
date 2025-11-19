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

class BackupServiceTest {

    private lateinit var storageProvider: StorageProvider
    private lateinit var encryptionService: EncryptionService
    private lateinit var versionHistoryService: VersionHistoryService
    private lateinit var backupService: BackupService
    private lateinit var tempFile: File

    @Before
    fun setup() {
        storageProvider = mockk(relaxed = true)
        encryptionService = mockk(relaxed = true)
        versionHistoryService = mockk(relaxed = true)

        backupService = BackupService(storageProvider, encryptionService, versionHistoryService)

        tempFile = createTempFile("backup-test", ".txt")
        tempFile.writeText("Test file content")
    }

    @After
    fun cleanup() {
        tempFile.delete()
        clearAllMocks()
    }

    @Test
    fun `backup creates full backup successfully`() = runBlocking {
        val sourceId = "user-123"
        val sourcePath = tempFile.absolutePath
        val checksum = "abc123"
        val encryptedStream = ByteArrayInputStream("encrypted".toByteArray())

        every { encryptionService.calculateChecksum(any()) } returns checksum
        every { encryptionService.encrypt(any()) } returns encryptedStream
        coEvery { storageProvider.upload(any(), any(), any()) } just Runs
        coEvery { versionHistoryService.createVersion(any(), any(), any(), any()) } just Runs

        val result = backupService.backup(sourceId, sourcePath, encrypted = true)

        assertNotNull(result)
        assertEquals(sourceId, result.sourceId)
        assertEquals(BackupType.FULL, result.type)
        assertTrue(result.encrypted)
        assertEquals(checksum, result.checksum)
        assertTrue(result.success)

        verify { encryptionService.calculateChecksum(any()) }
        verify { encryptionService.encrypt(any()) }
        coVerify { storageProvider.upload(match { it.startsWith("backups/$sourceId/") }, any(), any()) }
        coVerify { versionHistoryService.createVersion(any(), 1, any(), emptyList()) }
    }

    @Test
    fun `backup creates unencrypted backup when encrypted is false`() = runBlocking {
        val sourceId = "user-456"
        val sourcePath = tempFile.absolutePath
        val checksum = "def456"

        every { encryptionService.calculateChecksum(any()) } returns checksum
        coEvery { storageProvider.upload(any(), any(), any()) } just Runs
        coEvery { versionHistoryService.createVersion(any(), any(), any(), any()) } just Runs

        val result = backupService.backup(sourceId, sourcePath, encrypted = false)

        assertNotNull(result)
        assertFalse(result.encrypted)

        verify(exactly = 0) { encryptionService.encrypt(any()) }
        verify { encryptionService.calculateChecksum(any()) }
        coVerify { storageProvider.upload(any(), any(), any()) }
    }

    @Test
    fun `backup fails for non-existent source file`() = runBlocking {
        val sourceId = "user-789"
        val nonExistentPath = "/path/to/nonexistent/file.txt"

        val result = backupService.backup(sourceId, nonExistentPath)

        assertNull(result)

        verify(exactly = 0) { encryptionService.calculateChecksum(any()) }
        coVerify(exactly = 0) { storageProvider.upload(any(), any(), any()) }
    }

    @Test
    fun `backup includes tags in metadata`() = runBlocking {
        val sourceId = "user-tag"
        val sourcePath = tempFile.absolutePath
        val tags = mapOf("env" to "prod", "type" to "critical")

        every { encryptionService.calculateChecksum(any()) } returns "checksum"
        coEvery { storageProvider.upload(any(), any(), any()) } just Runs
        coEvery { versionHistoryService.createVersion(any(), any(), any(), any()) } just Runs

        val result = backupService.backup(sourceId, sourcePath, tags = tags)

        assertNotNull(result)

        coVerify {
            storageProvider.upload(
                any(),
                any(),
                match { metadata ->
                    metadata.any { it.key == "sourceId" && it.value == sourceId }
                }
            )
        }
    }

    @Test
    fun `incrementalBackup creates incremental backup with changes`() = runBlocking {
        val sourceId = "user-incremental"
        val sourcePath = tempFile.absolutePath
        val baseBackupId = "base-backup-123"

        val baseMetadata = BackupMetadata(
            backupId = baseBackupId,
            sourceId = sourceId,
            sourcePath = sourcePath,
            timestamp = java.time.Instant.now(),
            size = 100,
            checksum = "old-checksum",
            encrypted = true,
            version = 1,
            type = BackupType.FULL,
            tags = emptyMap()
        )

        coEvery { backupService.getBackupMetadata(baseBackupId) } returns baseMetadata
        every { encryptionService.calculateChecksum(any()) } returns "new-checksum"
        every { encryptionService.encrypt(any()) } returns ByteArrayInputStream("encrypted".toByteArray())
        coEvery { storageProvider.upload(any(), any(), any()) } just Runs
        coEvery { versionHistoryService.createVersion(any(), any(), any(), any()) } just Runs

        val result = backupService.incrementalBackup(sourceId, sourcePath, baseBackupId)

        assertNotNull(result)
        assertEquals(BackupType.INCREMENTAL, result.type)
        assertEquals(baseBackupId, result.incrementalBase)
        assertTrue(result.success)

        coVerify { versionHistoryService.createVersion(any(), 2, any(), match { it.isNotEmpty() }) }
    }

    @Test
    fun `incrementalBackup returns base backup when no changes detected`() = runBlocking {
        val sourceId = "user-no-change"
        val sourcePath = tempFile.absolutePath
        val baseBackupId = "base-backup-456"
        val sameChecksum = "same-checksum"

        val baseMetadata = BackupMetadata(
            backupId = baseBackupId,
            sourceId = sourceId,
            sourcePath = sourcePath,
            timestamp = java.time.Instant.now(),
            size = tempFile.length(),
            checksum = sameChecksum,
            encrypted = false,
            version = 1,
            type = BackupType.FULL,
            tags = emptyMap()
        )

        coEvery { backupService.getBackupMetadata(baseBackupId) } returns baseMetadata
        every { encryptionService.calculateChecksum(any()) } returns sameChecksum

        val result = backupService.incrementalBackup(sourceId, sourcePath, baseBackupId)

        assertNotNull(result)
        assertEquals(baseBackupId, result.backupId)
        assertTrue(result.success)
        assertEquals("No changes detected", result.message)

        coVerify(exactly = 0) { storageProvider.upload(any(), any(), any()) }
    }

    @Test
    fun `incrementalBackup fails when base backup not found`() = runBlocking {
        val sourceId = "user-no-base"
        val sourcePath = tempFile.absolutePath
        val baseBackupId = "nonexistent-base"

        coEvery { backupService.getBackupMetadata(baseBackupId) } returns null

        val result = backupService.incrementalBackup(sourceId, sourcePath, baseBackupId)

        assertNull(result)

        coVerify(exactly = 0) { storageProvider.upload(any(), any(), any()) }
    }

    @Test
    fun `listBackups returns all backups for sourceId`() = runBlocking {
        val sourceId = "user-list"
        val backupKeys = listOf(
            "backups/$sourceId/backup1.dat",
            "backups/$sourceId/backup2.dat"
        )

        val metadata1 = createTestMetadata("backup1", sourceId)
        val metadata2 = createTestMetadata("backup2", sourceId)

        coEvery { storageProvider.list("backups/$sourceId/") } returns backupKeys
        coEvery { storageProvider.getMetadata("backups/$sourceId/backup1.dat") } returns mapOf(
            "sourceId" to sourceId,
            "backupId" to "backup1"
        )
        coEvery { storageProvider.getMetadata("backups/$sourceId/backup2.dat") } returns mapOf(
            "sourceId" to sourceId,
            "backupId" to "backup2"
        )

        val backups = backupService.listBackups(sourceId)

        assertEquals(2, backups.size)

        coVerify { storageProvider.list("backups/$sourceId/") }
    }

    @Test
    fun `listBackups returns empty list when no backups exist`() = runBlocking {
        val sourceId = "user-empty"

        coEvery { storageProvider.list("backups/$sourceId/") } returns emptyList()

        val backups = backupService.listBackups(sourceId)

        assertTrue(backups.isEmpty())
    }

    @Test
    fun `deleteBackup removes backup and metadata`() = runBlocking {
        val backupId = "backup-to-delete"
        val sourceId = "user-delete"

        val metadata = BackupMetadata(
            backupId = backupId,
            sourceId = sourceId,
            sourcePath = "/path/to/file",
            timestamp = java.time.Instant.now(),
            size = 1024,
            checksum = "checksum",
            encrypted = false,
            version = 1,
            type = BackupType.FULL,
            tags = emptyMap()
        )

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.delete(any()) } returns true
        coEvery { versionHistoryService.deleteVersions(backupId) } returns true

        val result = backupService.deleteBackup(backupId)

        assertTrue(result)

        coVerify { storageProvider.delete("backups/$sourceId/$backupId.dat") }
        coVerify { versionHistoryService.deleteVersions(backupId) }
    }

    @Test
    fun `deleteBackup returns false when backup not found`() = runBlocking {
        val backupId = "nonexistent-backup"

        coEvery { backupService.getBackupMetadata(backupId) } returns null

        val result = backupService.deleteBackup(backupId)

        assertFalse(result)

        coVerify(exactly = 0) { storageProvider.delete(any()) }
    }

    @Test
    fun `getBackupMetadata returns metadata when exists`() = runBlocking {
        val backupId = "backup-meta"
        val sourceId = "user-meta"

        coEvery { storageProvider.list("backups/") } returns listOf("backups/$sourceId/$backupId.dat")
        coEvery { storageProvider.getMetadata("backups/$sourceId/$backupId.dat") } returns mapOf(
            "backupId" to backupId,
            "sourceId" to sourceId,
            "sourcePath" to "/test/path",
            "timestamp" to "2024-01-01T00:00:00Z",
            "size" to "1024",
            "checksum" to "abc123",
            "encrypted" to "false",
            "version" to "1",
            "type" to "FULL"
        )

        val metadata = backupService.getBackupMetadata(backupId)

        assertNotNull(metadata)
        assertEquals(backupId, metadata.backupId)
        assertEquals(sourceId, metadata.sourceId)
    }

    @Test
    fun `getBackupMetadata returns null when not found`() = runBlocking {
        val backupId = "nonexistent-meta"

        coEvery { storageProvider.list("backups/") } returns emptyList()

        val metadata = backupService.getBackupMetadata(backupId)

        assertNull(metadata)
    }

    @Test
    fun `backup handles storage upload failure gracefully`() = runBlocking {
        val sourceId = "user-fail"
        val sourcePath = tempFile.absolutePath

        every { encryptionService.calculateChecksum(any()) } returns "checksum"
        coEvery { storageProvider.upload(any(), any(), any()) } throws Exception("Storage error")

        assertFailsWith<Exception> {
            backupService.backup(sourceId, sourcePath)
        }
    }

    private fun createTestMetadata(backupId: String, sourceId: String) = BackupMetadata(
        backupId = backupId,
        sourceId = sourceId,
        sourcePath = "/test/path",
        timestamp = java.time.Instant.now(),
        size = 1024,
        checksum = "checksum",
        encrypted = false,
        version = 1,
        type = BackupType.FULL,
        tags = emptyMap()
    )
}
