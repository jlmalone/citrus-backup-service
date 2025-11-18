package com.citrus.backup.service

import com.citrus.backup.domain.*
import com.citrus.backup.encryption.EncryptionService
import com.citrus.backup.storage.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.time.Instant
import java.util.*

/**
 * Service for managing backups with incremental sync support
 */
class BackupService(
    private val storageProvider: StorageProvider,
    private val encryptionService: EncryptionService,
    private val versionHistoryService: VersionHistoryService
) {
    private val logger = LoggerFactory.getLogger(BackupService::class.java)
    private val json = Json { prettyPrint = true }

    /**
     * Perform a full backup
     */
    suspend fun backup(
        sourceId: String,
        sourcePath: String,
        encrypted: Boolean = true,
        tags: Map<String, String> = emptyMap()
    ): BackupResult {
        return withContext(Dispatchers.IO) {
            try {
                val sourceFile = File(sourcePath)
                if (!sourceFile.exists()) {
                    return@withContext BackupResult(
                        success = false,
                        backupId = null,
                        message = "Source path does not exist: $sourcePath"
                    )
                }

                val backupId = UUID.randomUUID().toString()
                val timestamp = Instant.now()

                // Calculate checksum before encryption
                val originalChecksum = FileInputStream(sourceFile).use { stream ->
                    encryptionService.calculateChecksum(stream)
                }

                // Prepare data stream
                var dataStream = FileInputStream(sourceFile)
                if (encrypted) {
                    dataStream = encryptionService.encrypt(dataStream).buffered() as FileInputStream
                }

                val size = dataStream.available().toLong()

                // Create metadata
                val metadata = BackupMetadata(
                    sourceId = sourceId,
                    sourcePath = sourcePath,
                    version = 1,
                    timestamp = timestamp,
                    tags = tags,
                    incrementalBase = null,
                    contentType = getContentType(sourceFile)
                )

                // Create backup object
                val backup = Backup(
                    id = backupId,
                    name = sourceFile.name,
                    path = "backups/$sourceId/$backupId/data",
                    createdAt = timestamp,
                    size = size,
                    checksum = originalChecksum,
                    encrypted = encrypted,
                    compressed = false,
                    metadata = metadata
                )

                // Upload data
                val uploadSuccess = storageProvider.upload(
                    key = backup.path,
                    data = dataStream,
                    metadata = mapOf(
                        "backup-id" to backupId,
                        "source-id" to sourceId,
                        "encrypted" to encrypted.toString(),
                        "checksum" to originalChecksum
                    )
                )

                if (!uploadSuccess) {
                    return@withContext BackupResult(
                        success = false,
                        backupId = null,
                        message = "Failed to upload backup data"
                    )
                }

                // Save backup metadata
                saveBackupMetadata(backup)

                // Create version entry
                versionHistoryService.createVersion(
                    backupId = backupId,
                    versionNumber = 1,
                    size = size,
                    changes = listOf(
                        FileChange(
                            path = sourcePath,
                            changeType = ChangeType.ADDED,
                            checksum = originalChecksum,
                            size = sourceFile.length()
                        )
                    ),
                    isIncremental = false
                )

                logger.info("Backup completed successfully: $backupId")
                BackupResult(
                    success = true,
                    backupId = backupId,
                    message = "Backup completed successfully",
                    bytesBackedUp = size,
                    timestamp = timestamp
                )
            } catch (e: Exception) {
                logger.error("Backup failed", e)
                BackupResult(
                    success = false,
                    backupId = null,
                    message = "Backup failed: ${e.message}"
                )
            }
        }
    }

    /**
     * Perform an incremental backup
     */
    suspend fun incrementalBackup(
        sourceId: String,
        sourcePath: String,
        baseBackupId: String,
        encrypted: Boolean = true
    ): BackupResult {
        return withContext(Dispatchers.IO) {
            try {
                val sourceFile = File(sourcePath)
                if (!sourceFile.exists()) {
                    return@withContext BackupResult(
                        success = false,
                        backupId = null,
                        message = "Source path does not exist: $sourcePath"
                    )
                }

                // Get base backup metadata
                val baseBackup = getBackupMetadata(baseBackupId)
                    ?: return@withContext BackupResult(
                        success = false,
                        backupId = null,
                        message = "Base backup not found: $baseBackupId"
                    )

                val backupId = UUID.randomUUID().toString()
                val timestamp = Instant.now()

                // Detect changes (simplified - in production, use more sophisticated diff)
                val changes = detectChanges(sourceFile, baseBackup)

                if (changes.isEmpty()) {
                    return@withContext BackupResult(
                        success = true,
                        backupId = baseBackupId,
                        message = "No changes detected, using existing backup",
                        bytesBackedUp = 0,
                        timestamp = timestamp
                    )
                }

                // Calculate checksum
                val checksum = FileInputStream(sourceFile).use { stream ->
                    encryptionService.calculateChecksum(stream)
                }

                // Prepare data stream
                var dataStream = FileInputStream(sourceFile)
                if (encrypted) {
                    dataStream = encryptionService.encrypt(dataStream).buffered() as FileInputStream
                }

                val size = dataStream.available().toLong()

                // Create metadata
                val metadata = BackupMetadata(
                    sourceId = sourceId,
                    sourcePath = sourcePath,
                    version = baseBackup.metadata.version + 1,
                    timestamp = timestamp,
                    tags = baseBackup.metadata.tags,
                    incrementalBase = baseBackupId,
                    contentType = getContentType(sourceFile)
                )

                // Create backup object
                val backup = Backup(
                    id = backupId,
                    name = sourceFile.name,
                    path = "backups/$sourceId/$backupId/data",
                    createdAt = timestamp,
                    size = size,
                    checksum = checksum,
                    encrypted = encrypted,
                    compressed = false,
                    metadata = metadata
                )

                // Upload data
                val uploadSuccess = storageProvider.upload(
                    key = backup.path,
                    data = dataStream,
                    metadata = mapOf(
                        "backup-id" to backupId,
                        "source-id" to sourceId,
                        "encrypted" to encrypted.toString(),
                        "checksum" to checksum,
                        "incremental-base" to baseBackupId
                    )
                )

                if (!uploadSuccess) {
                    return@withContext BackupResult(
                        success = false,
                        backupId = null,
                        message = "Failed to upload incremental backup data"
                    )
                }

                // Save backup metadata
                saveBackupMetadata(backup)

                // Create version entry
                versionHistoryService.createVersion(
                    backupId = backupId,
                    versionNumber = metadata.version,
                    size = size,
                    changes = changes,
                    isIncremental = true
                )

                logger.info("Incremental backup completed successfully: $backupId")
                BackupResult(
                    success = true,
                    backupId = backupId,
                    message = "Incremental backup completed successfully",
                    bytesBackedUp = size,
                    timestamp = timestamp
                )
            } catch (e: Exception) {
                logger.error("Incremental backup failed", e)
                BackupResult(
                    success = false,
                    backupId = null,
                    message = "Incremental backup failed: ${e.message}"
                )
            }
        }
    }

    /**
     * List all backups for a source
     */
    suspend fun listBackups(sourceId: String): List<Backup> {
        return withContext(Dispatchers.IO) {
            try {
                val objects = storageProvider.list("backups/$sourceId/")
                objects.mapNotNull { obj ->
                    if (obj.key.endsWith("/metadata.json")) {
                        val backupId = obj.key.split("/")[2]
                        getBackupMetadata(backupId)
                    } else null
                }
            } catch (e: Exception) {
                logger.error("Failed to list backups", e)
                emptyList()
            }
        }
    }

    /**
     * Delete a backup
     */
    suspend fun deleteBackup(backupId: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val backup = getBackupMetadata(backupId) ?: return@withContext false

                // Delete data
                storageProvider.delete(backup.path)

                // Delete metadata
                val metadataPath = backup.path.replace("/data", "/metadata.json")
                storageProvider.delete(metadataPath)

                logger.info("Backup deleted: $backupId")
                true
            } catch (e: Exception) {
                logger.error("Failed to delete backup: $backupId", e)
                false
            }
        }
    }

    private suspend fun saveBackupMetadata(backup: Backup) {
        val metadataJson = json.encodeToString(backup)
        val metadataPath = backup.path.replace("/data", "/metadata.json")
        storageProvider.upload(
            key = metadataPath,
            data = ByteArrayInputStream(metadataJson.toByteArray())
        )
    }

    suspend fun getBackupMetadata(backupId: String): Backup? {
        return try {
            // Try to find metadata in storage
            val objects = storageProvider.list("backups/")
            val metadataPath = objects.firstOrNull { it.key.contains(backupId) && it.key.endsWith("/metadata.json") }?.key
                ?: return null

            val stream = storageProvider.download(metadataPath) ?: return null
            val metadataJson = stream.bufferedReader().use { it.readText() }
            json.decodeFromString<Backup>(metadataJson)
        } catch (e: Exception) {
            logger.error("Failed to get backup metadata: $backupId", e)
            null
        }
    }

    private fun detectChanges(sourceFile: File, baseBackup: Backup): List<FileChange> {
        // Simplified change detection - in production, use file hashing and comparison
        return if (sourceFile.length() != baseBackup.size) {
            listOf(
                FileChange(
                    path = sourceFile.path,
                    changeType = ChangeType.MODIFIED,
                    checksum = null,
                    size = sourceFile.length()
                )
            )
        } else {
            emptyList()
        }
    }

    private fun getContentType(file: File): String {
        return when (file.extension.lowercase()) {
            "json" -> "application/json"
            "xml" -> "application/xml"
            "txt" -> "text/plain"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            else -> "application/octet-stream"
        }
    }
}
