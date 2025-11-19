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
import java.util.zip.ZipFile
import kotlin.test.*

class ExportServiceTest {

    private lateinit var storageProvider: StorageProvider
    private lateinit var encryptionService: EncryptionService
    private lateinit var backupService: BackupService
    private lateinit var versionHistoryService: VersionHistoryService
    private lateinit var exportService: ExportService
    private lateinit var tempDir: File

    @Before
    fun setup() {
        storageProvider = mockk(relaxed = true)
        encryptionService = mockk(relaxed = true)
        backupService = mockk(relaxed = true)
        versionHistoryService = mockk(relaxed = true)

        exportService = ExportService(storageProvider, encryptionService, backupService, versionHistoryService)

        tempDir = createTempDir("export-test")
    }

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
        clearAllMocks()
    }

    @Test
    fun `export creates ZIP file with data`() = runBlocking {
        val backupId = "backup-export-zip"
        val outputPath = File(tempDir, "export").absolutePath
        val backupData = "Backup content".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(backupData)
        coEvery { versionHistoryService.getVersions(backupId) } returns emptyList()

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP, includeMetadata = false)

        assertNotNull(result)
        assertTrue(result.success)
        assertTrue(result.exportPath.endsWith(".zip"))

        val exportedFile = File(result.exportPath)
        assertTrue(exportedFile.exists())

        coVerify { storageProvider.download("backups/${metadata.sourceId}/$backupId.dat") }
    }

    @Test
    fun `export ZIP includes metadata when requested`() = runBlocking {
        val backupId = "backup-with-meta"
        val outputPath = File(tempDir, "export-meta").absolutePath
        val backupData = "Data".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(backupData)
        coEvery { versionHistoryService.getVersions(backupId) } returns emptyList()

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP, includeMetadata = true)

        assertNotNull(result)
        assertTrue(result.success)

        // Check ZIP contains metadata.json
        val zipFile = ZipFile(result.exportPath)
        val entries = zipFile.entries().toList()

        assertTrue(entries.any { it.name == "backup.dat" })
        assertTrue(entries.any { it.name == "metadata.json" })

        zipFile.close()
    }

    @Test
    fun `export ZIP excludes metadata when not requested`() = runBlocking {
        val backupId = "backup-no-meta"
        val outputPath = File(tempDir, "export-no-meta").absolutePath
        val backupData = "Data".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(backupData)
        coEvery { versionHistoryService.getVersions(backupId) } returns emptyList()

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP, includeMetadata = false)

        assertNotNull(result)

        val zipFile = ZipFile(result.exportPath)
        val entries = zipFile.entries().toList()

        assertTrue(entries.any { it.name == "backup.dat" })
        assertFalse(entries.any { it.name == "metadata.json" })

        zipFile.close()
    }

    @Test
    fun `export creates TAR file`() = runBlocking {
        val backupId = "backup-tar"
        val outputPath = File(tempDir, "export-tar").absolutePath
        val backupData = "TAR data".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(backupData)
        coEvery { versionHistoryService.getVersions(backupId) } returns emptyList()

        val result = exportService.export(backupId, outputPath, ExportFormat.TAR)

        assertNotNull(result)
        assertTrue(result.success)
        assertTrue(result.exportPath.endsWith(".tar"))

        assertTrue(File(result.exportPath).exists())
    }

    @Test
    fun `export creates RAW files`() = runBlocking {
        val backupId = "backup-raw"
        val outputPath = File(tempDir, "export-raw").absolutePath
        val backupData = "Raw data".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(backupData)

        val result = exportService.export(backupId, outputPath, ExportFormat.RAW)

        assertNotNull(result)
        assertTrue(result.success)

        // Check data file
        val dataFile = File(outputPath, "$backupId.dat")
        assertTrue(dataFile.exists())
        assertContentEquals(backupData, dataFile.readBytes())

        // Check metadata file
        val metadataFile = File(outputPath, "$backupId.metadata.json")
        assertTrue(metadataFile.exists())
    }

    @Test
    fun `export fails when backup not found`() = runBlocking {
        val backupId = "nonexistent"
        val outputPath = File(tempDir, "nowhere").absolutePath

        coEvery { backupService.getBackupMetadata(backupId) } returns null

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP)

        assertNull(result)

        coVerify(exactly = 0) { storageProvider.download(any()) }
    }

    @Test
    fun `export creates output directory if missing`() = runBlocking {
        val backupId = "backup-mkdir"
        val outputPath = File(tempDir, "new/nested/dir").absolutePath
        val backupData = "Data".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = false)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(backupData)
        coEvery { versionHistoryService.getVersions(backupId) } returns emptyList()

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP)

        assertNotNull(result)
        assertTrue(File(outputPath).exists())
        assertTrue(File(result.exportPath).exists())
    }

    @Test
    fun `exportMultiple exports all backups`() = runBlocking {
        val backupIds = listOf("backup1", "backup2", "backup3")
        val outputPath = File(tempDir, "multi-export").absolutePath

        backupIds.forEach { backupId ->
            val metadata = createTestMetadata(backupId, encrypted = false)
            coEvery { backupService.getBackupMetadata(backupId) } returns metadata
            coEvery { storageProvider.download("backups/test-source/$backupId.dat") } returns
                ByteArrayInputStream("Data".toByteArray())
        }

        coEvery { versionHistoryService.getVersions(any()) } returns emptyList()

        val results = exportService.exportMultiple(backupIds, outputPath, ExportFormat.ZIP)

        assertEquals(3, results.size)

        backupIds.forEach { backupId ->
            assertTrue(results.containsKey(backupId))
            val result = results[backupId]
            assertNotNull(result)
            assertTrue(result.success)
        }
    }

    @Test
    fun `exportMultiple handles partial failures`() = runBlocking {
        val backupIds = listOf("backup-ok", "backup-fail", "backup-ok2")
        val outputPath = File(tempDir, "partial-export").absolutePath

        coEvery { backupService.getBackupMetadata("backup-ok") } returns
            createTestMetadata("backup-ok", encrypted = false)
        coEvery { backupService.getBackupMetadata("backup-fail") } returns null
        coEvery { backupService.getBackupMetadata("backup-ok2") } returns
            createTestMetadata("backup-ok2", encrypted = false)

        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream("Data".toByteArray())
        coEvery { versionHistoryService.getVersions(any()) } returns emptyList()

        val results = exportService.exportMultiple(backupIds, outputPath, ExportFormat.ZIP)

        assertEquals(3, results.size)

        assertNotNull(results["backup-ok"])
        assertTrue(results["backup-ok"]!!.success)

        assertNull(results["backup-fail"])

        assertNotNull(results["backup-ok2"])
        assertTrue(results["backup-ok2"]!!.success)
    }

    @Test
    fun `getExportSize returns backup size`() = runBlocking {
        val backupId = "backup-size"
        val size = 1024 * 1024L // 1MB

        val metadata = createTestMetadata(backupId, encrypted = false, size = size)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata

        val exportSize = exportService.getExportSize(backupId)

        assertEquals(size, exportSize)
    }

    @Test
    fun `getExportSize returns 0 for non-existent backup`() = runBlocking {
        val backupId = "nonexistent"

        coEvery { backupService.getBackupMetadata(backupId) } returns null

        val exportSize = exportService.getExportSize(backupId)

        assertEquals(0L, exportSize)
    }

    @Test
    fun `export handles encrypted backups`() = runBlocking {
        val backupId = "backup-encrypted"
        val outputPath = File(tempDir, "export-encrypted").absolutePath
        val encryptedData = "encrypted".toByteArray()

        val metadata = createTestMetadata(backupId, encrypted = true)

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream(encryptedData)
        coEvery { versionHistoryService.getVersions(backupId) } returns emptyList()

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP)

        assertNotNull(result)
        assertTrue(result.success)

        // Encrypted data should be exported as-is (not decrypted)
        coVerify(exactly = 0) { encryptionService.decrypt(any()) }
    }

    @Test
    fun `export includes version history in ZIP`() = runBlocking {
        val backupId = "backup-versions"
        val outputPath = File(tempDir, "export-versions").absolutePath

        val metadata = createTestMetadata(backupId, encrypted = false)

        val versions = listOf(
            BackupVersion("v1", backupId, 1, java.time.Instant.now(), listOf("Initial")),
            BackupVersion("v2", backupId, 2, java.time.Instant.now(), listOf("Updated"))
        )

        coEvery { backupService.getBackupMetadata(backupId) } returns metadata
        coEvery { storageProvider.download(any()) } returns ByteArrayInputStream("Data".toByteArray())
        coEvery { versionHistoryService.getVersions(backupId) } returns versions

        val result = exportService.export(backupId, outputPath, ExportFormat.ZIP, includeMetadata = true)

        assertNotNull(result)

        val zipFile = ZipFile(result.exportPath)
        val entries = zipFile.entries().toList()

        assertTrue(entries.any { it.name == "versions.json" })

        zipFile.close()

        coVerify { versionHistoryService.getVersions(backupId) }
    }

    private fun createTestMetadata(
        backupId: String,
        encrypted: Boolean = false,
        size: Long = 1024
    ) = BackupMetadata(
        backupId = backupId,
        sourceId = "test-source",
        sourcePath = "/test/path",
        timestamp = java.time.Instant.now(),
        size = size,
        checksum = "checksum",
        encrypted = encrypted,
        version = 1,
        type = BackupType.FULL,
        tags = emptyMap()
    )
}
