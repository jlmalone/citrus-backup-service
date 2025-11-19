package com.citrus.backup.service

import com.citrus.backup.domain.BackupVersion
import com.citrus.backup.storage.StorageProvider
import io.mockk.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import kotlin.test.*

class VersionHistoryServiceTest {

    private lateinit var storageProvider: StorageProvider
    private lateinit var versionHistoryService: VersionHistoryService

    @Before
    fun setup() {
        storageProvider = mockk(relaxed = true)
        versionHistoryService = VersionHistoryService(storageProvider)
    }

    @After
    fun cleanup() {
        clearAllMocks()
    }

    @Test
    fun `createVersion creates and saves new version`() = runBlocking {
        val backupId = "backup-123"
        val versionNumber = 1
        val changes = listOf("File created", "Initial backup")

        coEvery { storageProvider.upload(any(), any(), any()) } just Runs

        versionHistoryService.createVersion(backupId, versionNumber, changes)

        coVerify {
            storageProvider.upload(
                match { it.startsWith("versions/$backupId/") },
                any(),
                any()
            )
        }
    }

    @Test
    fun `getVersions returns all versions sorted by version number descending`() = runBlocking {
        val backupId = "backup-versions"

        val version1 = BackupVersion(
            versionId = "v1",
            backupId = backupId,
            version = 1,
            timestamp = java.time.Instant.now(),
            changes = emptyList()
        )

        val version2 = BackupVersion(
            versionId = "v2",
            backupId = backupId,
            version = 2,
            timestamp = java.time.Instant.now(),
            changes = emptyList()
        )

        val version3 = BackupVersion(
            versionId = "v3",
            backupId = backupId,
            version = 3,
            timestamp = java.time.Instant.now(),
            changes = emptyList()
        )

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json",
            "versions/$backupId/v2.json",
            "versions/$backupId/v3.json"
        )

        coEvery { storageProvider.download("versions/$backupId/v1.json") } returns
            ByteArrayInputStream(Json.encodeToString(version1).toByteArray())
        coEvery { storageProvider.download("versions/$backupId/v2.json") } returns
            ByteArrayInputStream(Json.encodeToString(version2).toByteArray())
        coEvery { storageProvider.download("versions/$backupId/v3.json") } returns
            ByteArrayInputStream(Json.encodeToString(version3).toByteArray())

        val versions = versionHistoryService.getVersions(backupId)

        assertEquals(3, versions.size)
        assertEquals(3, versions[0].version) // Sorted descending
        assertEquals(2, versions[1].version)
        assertEquals(1, versions[2].version)
    }

    @Test
    fun `getVersions returns empty list when no versions exist`() = runBlocking {
        val backupId = "backup-no-versions"

        coEvery { storageProvider.list("versions/$backupId/") } returns emptyList()

        val versions = versionHistoryService.getVersions(backupId)

        assertTrue(versions.isEmpty())
    }

    @Test
    fun `getVersion returns specific version`() = runBlocking {
        val backupId = "backup-specific"
        val versionNumber = 2

        val expectedVersion = BackupVersion(
            versionId = "v2-id",
            backupId = backupId,
            version = versionNumber,
            timestamp = java.time.Instant.now(),
            changes = listOf("Updated file")
        )

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json",
            "versions/$backupId/v2.json"
        )

        coEvery { storageProvider.download("versions/$backupId/v1.json") } returns
            ByteArrayInputStream(Json.encodeToString(
                BackupVersion("v1", backupId, 1, java.time.Instant.now(), emptyList())
            ).toByteArray())

        coEvery { storageProvider.download("versions/$backupId/v2.json") } returns
            ByteArrayInputStream(Json.encodeToString(expectedVersion).toByteArray())

        val version = versionHistoryService.getVersion(backupId, versionNumber)

        assertNotNull(version)
        assertEquals(versionNumber, version.version)
        assertEquals(backupId, version.backupId)
    }

    @Test
    fun `getVersion returns null when version not found`() = runBlocking {
        val backupId = "backup-missing-version"
        val versionNumber = 99

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json"
        )

        coEvery { storageProvider.download("versions/$backupId/v1.json") } returns
            ByteArrayInputStream(Json.encodeToString(
                BackupVersion("v1", backupId, 1, java.time.Instant.now(), emptyList())
            ).toByteArray())

        val version = versionHistoryService.getVersion(backupId, versionNumber)

        assertNull(version)
    }

    @Test
    fun `getLatestVersion returns version with highest number`() = runBlocking {
        val backupId = "backup-latest"

        val versions = listOf(
            BackupVersion("v1", backupId, 1, java.time.Instant.now(), emptyList()),
            BackupVersion("v3", backupId, 3, java.time.Instant.now(), emptyList()),
            BackupVersion("v2", backupId, 2, java.time.Instant.now(), emptyList())
        )

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json",
            "versions/$backupId/v2.json",
            "versions/$backupId/v3.json"
        )

        versions.forEach { version ->
            coEvery { storageProvider.download("versions/$backupId/v${version.version}.json") } returns
                ByteArrayInputStream(Json.encodeToString(version).toByteArray())
        }

        val latest = versionHistoryService.getLatestVersion(backupId)

        assertNotNull(latest)
        assertEquals(3, latest.version)
    }

    @Test
    fun `getLatestVersion returns null when no versions exist`() = runBlocking {
        val backupId = "backup-no-latest"

        coEvery { storageProvider.list("versions/$backupId/") } returns emptyList()

        val latest = versionHistoryService.getLatestVersion(backupId)

        assertNull(latest)
    }

    @Test
    fun `deleteVersions removes all versions for backup`() = runBlocking {
        val backupId = "backup-delete-all"

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json",
            "versions/$backupId/v2.json",
            "versions/$backupId/v3.json"
        )

        coEvery { storageProvider.delete(any()) } returns true

        val result = versionHistoryService.deleteVersions(backupId)

        assertTrue(result)

        coVerify(exactly = 3) { storageProvider.delete(any()) }
        coVerify { storageProvider.delete("versions/$backupId/v1.json") }
        coVerify { storageProvider.delete("versions/$backupId/v2.json") }
        coVerify { storageProvider.delete("versions/$backupId/v3.json") }
    }

    @Test
    fun `deleteVersions returns true when no versions to delete`() = runBlocking {
        val backupId = "backup-empty-delete"

        coEvery { storageProvider.list("versions/$backupId/") } returns emptyList()

        val result = versionHistoryService.deleteVersions(backupId)

        assertTrue(result)

        coVerify(exactly = 0) { storageProvider.delete(any()) }
    }

    @Test
    fun `deleteVersions returns false on storage failure`() = runBlocking {
        val backupId = "backup-delete-fail"

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json"
        )

        coEvery { storageProvider.delete(any()) } returns false

        val result = versionHistoryService.deleteVersions(backupId)

        assertFalse(result)
    }

    @Test
    fun `createVersion stores changes list correctly`() = runBlocking {
        val backupId = "backup-changes"
        val versionNumber = 1
        val changes = listOf(
            "Created directory /docs",
            "Added file report.pdf",
            "Modified config.json"
        )

        var capturedData: ByteArray? = null

        coEvery {
            storageProvider.upload(any(), capture(slot<java.io.InputStream>()), any())
        } answers {
            capturedData = secondArg<java.io.InputStream>().readBytes()
        }

        versionHistoryService.createVersion(backupId, versionNumber, changes)

        assertNotNull(capturedData)

        val savedVersion = Json.decodeFromString<BackupVersion>(String(capturedData!!))
        assertEquals(backupId, savedVersion.backupId)
        assertEquals(versionNumber, savedVersion.version)
        assertEquals(3, savedVersion.changes.size)
        assertTrue(savedVersion.changes.contains("Created directory /docs"))
    }

    @Test
    fun `createVersion generates unique version IDs`() = runBlocking {
        val backupId = "backup-unique-ids"
        val capturedKeys = mutableListOf<String>()

        coEvery {
            storageProvider.upload(capture(capturedKeys), any(), any())
        } just Runs

        versionHistoryService.createVersion(backupId, 1, emptyList())
        versionHistoryService.createVersion(backupId, 2, emptyList())

        assertEquals(2, capturedKeys.size)
        assertNotEquals(capturedKeys[0], capturedKeys[1])
    }

    @Test
    fun `handles malformed JSON gracefully`() = runBlocking {
        val backupId = "backup-malformed"

        coEvery { storageProvider.list("versions/$backupId/") } returns listOf(
            "versions/$backupId/v1.json"
        )

        coEvery { storageProvider.download("versions/$backupId/v1.json") } returns
            ByteArrayInputStream("invalid json".toByteArray())

        assertFailsWith<Exception> {
            versionHistoryService.getVersions(backupId)
        }
    }
}
