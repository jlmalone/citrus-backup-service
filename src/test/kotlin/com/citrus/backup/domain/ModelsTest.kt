package com.citrus.backup.domain

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test
import java.time.Instant
import kotlin.test.*

class ModelsTest {

    private val json = Json { prettyPrint = true }

    @Test
    fun `Backup serializes to JSON correctly`() {
        val backup = Backup(
            id = "backup-123",
            name = "test-backup",
            path = "/backups/test",
            createdAt = Instant.parse("2024-01-01T00:00:00Z"),
            size = 1024L,
            checksum = "abc123",
            encrypted = true,
            compressed = false,
            metadata = BackupMetadata(
                sourceId = "user-1",
                sourcePath = "/data",
                version = 1,
                timestamp = Instant.parse("2024-01-01T00:00:00Z"),
                tags = emptyMap()
            )
        )

        val jsonString = json.encodeToString(backup)

        assertTrue(jsonString.contains("backup-123"))
        assertTrue(jsonString.contains("test-backup"))
        assertTrue(jsonString.contains("abc123"))
    }

    @Test
    fun `Backup deserializes from JSON correctly`() {
        val jsonString = """
            {
                "id": "backup-456",
                "name": "restore-test",
                "path": "/backups/restore",
                "createdAt": "2024-01-01T00:00:00Z",
                "size": 2048,
                "checksum": "def456",
                "encrypted": false,
                "compressed": true,
                "metadata": {
                    "sourceId": "user-2",
                    "sourcePath": "/source",
                    "version": 2,
                    "timestamp": "2024-01-01T00:00:00Z",
                    "tags": {},
                    "contentType": "application/octet-stream"
                }
            }
        """.trimIndent()

        val backup = json.decodeFromString<Backup>(jsonString)

        assertEquals("backup-456", backup.id)
        assertEquals("restore-test", backup.name)
        assertEquals(2048L, backup.size)
        assertFalse(backup.encrypted)
        assertTrue(backup.compressed)
    }

    @Test
    fun `BackupMetadata handles null incrementalBase`() {
        val metadata = BackupMetadata(
            sourceId = "user",
            sourcePath = "/path",
            version = 1,
            timestamp = Instant.now(),
            tags = emptyMap(),
            incrementalBase = null
        )

        val jsonString = json.encodeToString(metadata)
        val deserialized = json.decodeFromString<BackupMetadata>(jsonString)

        assertNull(deserialized.incrementalBase)
    }

    @Test
    fun `BackupMetadata with incrementalBase serializes correctly`() {
        val metadata = BackupMetadata(
            sourceId = "user",
            sourcePath = "/path",
            version = 2,
            timestamp = Instant.now(),
            tags = emptyMap(),
            incrementalBase = "base-backup-123"
        )

        val jsonString = json.encodeToString(metadata)

        assertTrue(jsonString.contains("base-backup-123"))

        val deserialized = json.decodeFromString<BackupMetadata>(jsonString)
        assertEquals("base-backup-123", deserialized.incrementalBase)
    }

    @Test
    fun `BackupMetadata handles empty tags map`() {
        val metadata = BackupMetadata(
            sourceId = "user",
            sourcePath = "/path",
            version = 1,
            timestamp = Instant.now(),
            tags = emptyMap()
        )

        val jsonString = json.encodeToString(metadata)
        val deserialized = json.decodeFromString<BackupMetadata>(jsonString)

        assertTrue(deserialized.tags.isEmpty())
    }

    @Test
    fun `BackupMetadata tags serialize correctly`() {
        val tags = mapOf(
            "env" to "production",
            "priority" to "high",
            "region" to "us-west"
        )

        val metadata = BackupMetadata(
            sourceId = "user",
            sourcePath = "/path",
            version = 1,
            timestamp = Instant.now(),
            tags = tags
        )

        val jsonString = json.encodeToString(metadata)
        val deserialized = json.decodeFromString<BackupMetadata>(jsonString)

        assertEquals(3, deserialized.tags.size)
        assertEquals("production", deserialized.tags["env"])
        assertEquals("high", deserialized.tags["priority"])
        assertEquals("us-west", deserialized.tags["region"])
    }

    @Test
    fun `BackupVersion serializes correctly`() {
        val version = BackupVersion(
            versionId = "v1",
            backupId = "backup-123",
            versionNumber = 1,
            timestamp = Instant.parse("2024-01-01T00:00:00Z"),
            size = 1024L,
            changes = listOf(
                FileChange("/file1.txt", ChangeType.ADDED, "checksum1", 100L),
                FileChange("/file2.txt", ChangeType.MODIFIED, "checksum2", 200L)
            ),
            isIncremental = true
        )

        val jsonString = json.encodeToString(version)

        assertTrue(jsonString.contains("v1"))
        assertTrue(jsonString.contains("backup-123"))
        assertTrue(jsonString.contains("ADDED"))
        assertTrue(jsonString.contains("MODIFIED"))
    }

    @Test
    fun `BackupVersion deserializes correctly`() {
        val jsonString = """
            {
                "versionId": "v2",
                "backupId": "backup-456",
                "versionNumber": 2,
                "timestamp": "2024-01-02T00:00:00Z",
                "size": 2048,
                "changes": [
                    {
                        "path": "/deleted.txt",
                        "changeType": "DELETED",
                        "checksum": null,
                        "size": 0
                    }
                ],
                "isIncremental": true
            }
        """.trimIndent()

        val version = json.decodeFromString<BackupVersion>(jsonString)

        assertEquals("v2", version.versionId)
        assertEquals(2, version.versionNumber)
        assertEquals(1, version.changes.size)
        assertEquals(ChangeType.DELETED, version.changes[0].changeType)
    }

    @Test
    fun `FileChange with null checksum serializes correctly`() {
        val change = FileChange(
            path = "/deleted-file.txt",
            changeType = ChangeType.DELETED,
            checksum = null,
            size = 0L
        )

        val jsonString = json.encodeToString(change)
        val deserialized = json.decodeFromString<FileChange>(jsonString)

        assertNull(deserialized.checksum)
        assertEquals(ChangeType.DELETED, deserialized.changeType)
    }

    @Test
    fun `ChangeType enum values serialize as strings`() {
        val changes = listOf(
            FileChange("/added", ChangeType.ADDED, "c1", 10),
            FileChange("/modified", ChangeType.MODIFIED, "c2", 20),
            FileChange("/deleted", ChangeType.DELETED, null, 0)
        )

        val jsonString = json.encodeToString(changes)

        assertTrue(jsonString.contains("\"ADDED\""))
        assertTrue(jsonString.contains("\"MODIFIED\""))
        assertTrue(jsonString.contains("\"DELETED\""))
    }

    @Test
    fun `BackupResult serializes successfully`() {
        val result = BackupResult(
            success = true,
            backupId = "result-123",
            message = "Backup completed",
            bytesBackedUp = 1024L,
            timestamp = Instant.parse("2024-01-01T00:00:00Z")
        )

        val jsonString = json.encodeToString(result)

        assertTrue(jsonString.contains("result-123"))
        assertTrue(jsonString.contains("Backup completed"))
        assertTrue(jsonString.contains("1024"))
    }

    @Test
    fun `BackupResult with failure serializes correctly`() {
        val result = BackupResult(
            success = false,
            backupId = null,
            message = "Backup failed: source not found"
        )

        val jsonString = json.encodeToString(result)

        assertTrue(jsonString.contains("false"))
        assertTrue(jsonString.contains("Backup failed"))
        assertTrue(jsonString.contains("null") || !jsonString.contains("backupId\":"))
    }

    @Test
    fun `RestoreResult serializes correctly`() {
        val result = RestoreResult(
            success = true,
            message = "Restore completed",
            bytesRestored = 2048L,
            conflictsResolved = 3
        )

        val jsonString = json.encodeToString(result)

        assertTrue(jsonString.contains("true"))
        assertTrue(jsonString.contains("Restore completed"))
        assertTrue(jsonString.contains("2048"))
        assertTrue(jsonString.contains("3"))
    }

    @Test
    fun `ConflictResolution enum serializes as string`() {
        val strategies = listOf(
            ConflictResolution.OVERWRITE,
            ConflictResolution.KEEP_EXISTING,
            ConflictResolution.RENAME_NEW,
            ConflictResolution.MERGE
        )

        strategies.forEach { strategy ->
            val jsonString = json.encodeToString(strategy)
            assertTrue(jsonString.contains(strategy.name))
        }
    }

    @Test
    fun `ExportFormat enum serializes as string`() {
        val formats = listOf(
            ExportFormat.TAR,
            ExportFormat.ZIP,
            ExportFormat.RAW
        )

        formats.forEach { format ->
            val jsonString = json.encodeToString(format)
            assertTrue(jsonString.contains(format.name))
        }
    }

    @Test
    fun `ExportRequest serializes with all fields`() {
        val request = ExportRequest(
            backupId = "backup-export",
            format = ExportFormat.ZIP,
            includeMetadata = true,
            versionId = "v3"
        )

        val jsonString = json.encodeToString(request)

        assertTrue(jsonString.contains("backup-export"))
        assertTrue(jsonString.contains("ZIP"))
        assertTrue(jsonString.contains("true"))
        assertTrue(jsonString.contains("v3"))
    }

    @Test
    fun `ExportRequest with null versionId serializes correctly`() {
        val request = ExportRequest(
            backupId = "backup-export",
            format = ExportFormat.RAW,
            includeMetadata = false,
            versionId = null
        )

        val jsonString = json.encodeToString(request)
        val deserialized = json.decodeFromString<ExportRequest>(jsonString)

        assertNull(deserialized.versionId)
        assertFalse(deserialized.includeMetadata)
    }

    @Test
    fun `StorageProvider enum has all expected values`() {
        val providers = StorageProvider.values()

        assertEquals(3, providers.size)
        assertTrue(providers.contains(StorageProvider.S3))
        assertTrue(providers.contains(StorageProvider.GCS))
        assertTrue(providers.contains(StorageProvider.LOCAL))
    }

    @Test
    fun `InstantSerializer handles ISO-8601 format`() {
        val timestamp = Instant.parse("2024-12-25T10:30:45.123Z")

        val metadata = BackupMetadata(
            sourceId = "user",
            sourcePath = "/path",
            version = 1,
            timestamp = timestamp,
            tags = emptyMap()
        )

        val jsonString = json.encodeToString(metadata)
        val deserialized = json.decodeFromString<BackupMetadata>(jsonString)

        assertEquals(timestamp, deserialized.timestamp)
    }

    @Test
    fun `models handle Unicode characters in strings`() {
        val metadata = BackupMetadata(
            sourceId = "用户-123",
            sourcePath = "/путь/到/文件",
            version = 1,
            timestamp = Instant.now(),
            tags = mapOf("名称" to "值", "имя" to "значение")
        )

        val jsonString = json.encodeToString(metadata)
        val deserialized = json.decodeFromString<BackupMetadata>(jsonString)

        assertEquals("用户-123", deserialized.sourceId)
        assertEquals("/путь/到/文件", deserialized.sourcePath)
        assertEquals("值", deserialized.tags["名称"])
        assertEquals("значение", deserialized.tags["имя"])
    }

    @Test
    fun `large size values serialize correctly`() {
        val largeSize = Long.MAX_VALUE

        val backup = Backup(
            id = "large-backup",
            name = "huge-file",
            path = "/backups/huge",
            createdAt = Instant.now(),
            size = largeSize,
            checksum = "checksum",
            encrypted = false,
            compressed = false,
            metadata = BackupMetadata(
                sourceId = "user",
                sourcePath = "/path",
                version = 1,
                timestamp = Instant.now(),
                tags = emptyMap()
            )
        )

        val jsonString = json.encodeToString(backup)
        val deserialized = json.decodeFromString<Backup>(jsonString)

        assertEquals(largeSize, deserialized.size)
    }
}
