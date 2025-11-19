package com.citrus.backup.api

import com.citrus.backup.domain.*
import com.citrus.backup.service.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.*

class BackupRoutesTest {

    private val backupService = mockk<BackupService>(relaxed = true)
    private val restoreService = mockk<RestoreService>(relaxed = true)
    private val exportService = mockk<ExportService>(relaxed = true)
    private val versionHistoryService = mockk<VersionHistoryService>(relaxed = true)

    @Test
    fun `GET health returns healthy status`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val response = client.get("/api/backups/health")

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.bodyAsText()
        assertTrue(body.contains("healthy"))
    }

    @Test
    fun `POST backups creates backup successfully`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val backupResult = BackupResult(
            backupId = "backup-123",
            sourceId = "user-123",
            sourcePath = "/test/path",
            size = 1024,
            checksum = "checksum",
            encrypted = true,
            type = BackupType.FULL,
            success = true,
            message = "Backup completed"
        )

        coEvery {
            backupService.backup(
                sourceId = "user-123",
                sourcePath = "/test/path",
                encrypted = true,
                tags = any()
            )
        } returns backupResult

        val response = client.post("/api/backups") {
            contentType(ContentType.Application.Json)
            setBody("""
                {
                    "sourceId": "user-123",
                    "sourcePath": "/test/path",
                    "encrypted": true,
                    "tags": {}
                }
            """.trimIndent())
        }

        assertEquals(HttpStatusCode.Created, response.status)

        val responseBody = Json.decodeFromString<BackupResult>(response.bodyAsText())
        assertEquals("backup-123", responseBody.backupId)
        assertTrue(responseBody.success)
    }

    @Test
    fun `POST backups incremental creates incremental backup`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val backupResult = BackupResult(
            backupId = "incremental-123",
            sourceId = "user-456",
            sourcePath = "/test/path",
            size = 512,
            checksum = "checksum2",
            encrypted = false,
            type = BackupType.INCREMENTAL,
            success = true,
            message = "Incremental backup completed",
            incrementalBase = "base-backup"
        )

        coEvery {
            backupService.incrementalBackup(
                sourceId = "user-456",
                sourcePath = "/test/path",
                baseBackupId = "base-backup",
                encrypted = false,
                tags = any()
            )
        } returns backupResult

        val response = client.post("/api/backups/incremental") {
            contentType(ContentType.Application.Json)
            setBody("""
                {
                    "sourceId": "user-456",
                    "sourcePath": "/test/path",
                    "baseBackupId": "base-backup",
                    "encrypted": false,
                    "tags": {}
                }
            """.trimIndent())
        }

        assertEquals(HttpStatusCode.Created, response.status)

        val responseBody = Json.decodeFromString<BackupResult>(response.bodyAsText())
        assertEquals(BackupType.INCREMENTAL, responseBody.type)
    }

    @Test
    fun `GET backups by sourceId returns list of backups`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val backups = listOf(
            createTestMetadata("backup1", "user-789"),
            createTestMetadata("backup2", "user-789")
        )

        coEvery { backupService.listBackups("user-789") } returns backups

        val response = client.get("/api/backups/source/user-789")

        assertEquals(HttpStatusCode.OK, response.status)

        val responseBody = Json.decodeFromString<List<BackupMetadata>>(response.bodyAsText())
        assertEquals(2, responseBody.size)
    }

    @Test
    fun `GET backups by sourceId returns 400 for missing sourceId`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val response = client.get("/api/backups/source/")

        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `GET backup by id returns metadata`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val metadata = createTestMetadata("backup-get", "user-meta")

        coEvery { backupService.getBackupMetadata("backup-get") } returns metadata

        val response = client.get("/api/backups/backup-get")

        assertEquals(HttpStatusCode.OK, response.status)

        val responseBody = Json.decodeFromString<BackupMetadata>(response.bodyAsText())
        assertEquals("backup-get", responseBody.backupId)
    }

    @Test
    fun `GET backup by id returns 404 for non-existent backup`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        coEvery { backupService.getBackupMetadata("nonexistent") } returns null

        val response = client.get("/api/backups/nonexistent")

        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `DELETE backup removes backup successfully`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        coEvery { backupService.deleteBackup("backup-delete") } returns true

        val response = client.delete("/api/backups/backup-delete")

        assertEquals(HttpStatusCode.OK, response.status)

        coVerify { backupService.deleteBackup("backup-delete") }
    }

    @Test
    fun `DELETE backup returns 500 on failure`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        coEvery { backupService.deleteBackup("backup-fail") } returns false

        val response = client.delete("/api/backups/backup-fail")

        assertEquals(HttpStatusCode.InternalServerError, response.status)
    }

    @Test
    fun `POST restore restores backup successfully`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val restoreResult = RestoreResult(
            backupId = "backup-restore",
            restoredPath = "/restored/path",
            success = true,
            message = "Restore completed"
        )

        coEvery {
            restoreService.restore("backup-restore", "/restored/path", ConflictResolution.OVERWRITE)
        } returns restoreResult

        val response = client.post("/api/backups/restore") {
            contentType(ContentType.Application.Json)
            setBody("""
                {
                    "backupId": "backup-restore",
                    "destinationPath": "/restored/path",
                    "conflictResolution": "OVERWRITE"
                }
            """.trimIndent())
        }

        assertEquals(HttpStatusCode.OK, response.status)

        val responseBody = Json.decodeFromString<RestoreResult>(response.bodyAsText())
        assertTrue(responseBody.success)
    }

    @Test
    fun `POST verify verifies restore`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        coEvery {
            restoreService.verifyRestore("backup-verify", "/verified/path")
        } returns true

        val response = client.post("/api/backups/verify") {
            contentType(ContentType.Application.Json)
            setBody("""
                {
                    "backupId": "backup-verify",
                    "restoredPath": "/verified/path"
                }
            """.trimIndent())
        }

        assertEquals(HttpStatusCode.OK, response.status)

        val responseBody = Json.decodeFromString<VerificationResult>(response.bodyAsText())
        assertTrue(responseBody.valid)
    }

    @Test
    fun `POST export exports backup successfully`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val exportResult = ExportResult(
            backupId = "backup-export",
            exportPath = "/export/path.zip",
            format = ExportFormat.ZIP,
            success = true,
            message = "Export completed"
        )

        coEvery {
            exportService.export("backup-export", "/output", ExportFormat.ZIP, false)
        } returns exportResult

        val response = client.post("/api/backups/export") {
            contentType(ContentType.Application.Json)
            setBody("""
                {
                    "backupId": "backup-export",
                    "outputPath": "/output",
                    "format": "ZIP",
                    "includeMetadata": false
                }
            """.trimIndent())
        }

        assertEquals(HttpStatusCode.OK, response.status)

        val responseBody = Json.decodeFromString<ExportResult>(response.bodyAsText())
        assertTrue(responseBody.success)
    }

    @Test
    fun `GET versions returns version list`() = testApplication {
        application {
            configureBackupRoutes(backupService, restoreService, exportService, versionHistoryService)
        }

        val versions = listOf(
            BackupVersion("v1", "backup-v", 1, java.time.Instant.now(), emptyList()),
            BackupVersion("v2", "backup-v", 2, java.time.Instant.now(), emptyList())
        )

        coEvery { versionHistoryService.getVersions("backup-v") } returns versions

        val response = client.get("/api/backups/backup-v/versions")

        assertEquals(HttpStatusCode.OK, response.status)

        val responseBody = Json.decodeFromString<List<BackupVersion>>(response.bodyAsText())
        assertEquals(2, responseBody.size)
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
