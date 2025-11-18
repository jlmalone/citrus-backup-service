package com.citrus.backup.service

import com.citrus.backup.domain.BackupVersion
import com.citrus.backup.domain.FileChange
import com.citrus.backup.storage.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.time.Instant
import java.util.*

/**
 * Service for managing backup version history
 */
class VersionHistoryService(
    private val storageProvider: StorageProvider
) {
    private val logger = LoggerFactory.getLogger(VersionHistoryService::class.java)
    private val json = Json { prettyPrint = true }

    /**
     * Create a new version entry
     */
    suspend fun createVersion(
        backupId: String,
        versionNumber: Int,
        size: Long,
        changes: List<FileChange>,
        isIncremental: Boolean
    ): BackupVersion {
        return withContext(Dispatchers.IO) {
            val versionId = UUID.randomUUID().toString()
            val version = BackupVersion(
                versionId = versionId,
                backupId = backupId,
                versionNumber = versionNumber,
                timestamp = Instant.now(),
                size = size,
                changes = changes,
                isIncremental = isIncremental
            )

            // Save version metadata
            saveVersion(version)

            logger.info("Created version $versionNumber for backup $backupId")
            version
        }
    }

    /**
     * Get all versions for a backup
     */
    suspend fun getVersions(backupId: String): List<BackupVersion> {
        return withContext(Dispatchers.IO) {
            try {
                val versions = mutableListOf<BackupVersion>()
                val objects = storageProvider.list("versions/$backupId/")

                for (obj in objects) {
                    if (obj.key.endsWith(".json")) {
                        storageProvider.download(obj.key)?.use { stream ->
                            val versionJson = stream.bufferedReader().readText()
                            val version = json.decodeFromString<BackupVersion>(versionJson)
                            versions.add(version)
                        }
                    }
                }

                versions.sortedByDescending { it.versionNumber }
            } catch (e: Exception) {
                logger.error("Failed to get versions for backup: $backupId", e)
                emptyList()
            }
        }
    }

    /**
     * Get a specific version
     */
    suspend fun getVersion(versionId: String): BackupVersion? {
        return withContext(Dispatchers.IO) {
            try {
                val objects = storageProvider.list("versions/")
                val versionPath = objects.firstOrNull { it.key.contains(versionId) }?.key
                    ?: return@withContext null

                storageProvider.download(versionPath)?.use { stream ->
                    val versionJson = stream.bufferedReader().readText()
                    json.decodeFromString<BackupVersion>(versionJson)
                }
            } catch (e: Exception) {
                logger.error("Failed to get version: $versionId", e)
                null
            }
        }
    }

    /**
     * Get the latest version for a backup
     */
    suspend fun getLatestVersion(backupId: String): BackupVersion? {
        return getVersions(backupId).maxByOrNull { it.versionNumber }
    }

    /**
     * Delete all versions for a backup
     */
    suspend fun deleteVersions(backupId: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val objects = storageProvider.list("versions/$backupId/")
                objects.forEach { obj ->
                    storageProvider.delete(obj.key)
                }
                logger.info("Deleted all versions for backup: $backupId")
                true
            } catch (e: Exception) {
                logger.error("Failed to delete versions for backup: $backupId", e)
                false
            }
        }
    }

    private suspend fun saveVersion(version: BackupVersion) {
        val versionJson = json.encodeToString(version)
        val versionPath = "versions/${version.backupId}/${version.versionId}.json"
        storageProvider.upload(
            key = versionPath,
            data = ByteArrayInputStream(versionJson.toByteArray())
        )
    }
}
