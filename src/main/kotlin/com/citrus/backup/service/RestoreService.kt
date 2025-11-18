package com.citrus.backup.service

import com.citrus.backup.domain.ConflictResolution
import com.citrus.backup.domain.RestoreResult
import com.citrus.backup.encryption.EncryptionService
import com.citrus.backup.storage.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.File
import java.io.FileOutputStream
import java.time.Instant

/**
 * Service for restoring backups with conflict resolution
 */
class RestoreService(
    private val storageProvider: StorageProvider,
    private val encryptionService: EncryptionService,
    private val backupService: BackupService
) {
    private val logger = LoggerFactory.getLogger(RestoreService::class.java)

    /**
     * Restore a backup to a destination path
     */
    suspend fun restore(
        backupId: String,
        destinationPath: String,
        conflictResolution: ConflictResolution = ConflictResolution.OVERWRITE,
        versionId: String? = null
    ): RestoreResult {
        return withContext(Dispatchers.IO) {
            try {
                // Get backup metadata
                val backup = backupService.getBackupMetadata(backupId)
                    ?: return@withContext RestoreResult(
                        success = false,
                        message = "Backup not found: $backupId"
                    )

                val destinationFile = File(destinationPath)
                var conflictsResolved = 0

                // Handle conflicts
                if (destinationFile.exists()) {
                    when (conflictResolution) {
                        ConflictResolution.KEEP_EXISTING -> {
                            return@withContext RestoreResult(
                                success = true,
                                message = "Destination already exists, keeping existing file",
                                bytesRestored = 0,
                                conflictsResolved = 1
                            )
                        }
                        ConflictResolution.RENAME_NEW -> {
                            val newPath = generateUniqueFileName(destinationPath)
                            return@withContext restoreToPath(backup.path, newPath, backup.encrypted, backup.checksum)
                                .copy(conflictsResolved = 1)
                        }
                        ConflictResolution.MERGE -> {
                            // For simplicity, merge is treated as overwrite for binary files
                            // In production, implement proper merge logic for text files
                            logger.warn("MERGE not fully implemented, using OVERWRITE strategy")
                            conflictsResolved = 1
                        }
                        ConflictResolution.OVERWRITE -> {
                            conflictsResolved = 1
                        }
                    }
                }

                // Ensure parent directory exists
                destinationFile.parentFile?.mkdirs()

                // Download and restore
                val result = restoreToPath(backup.path, destinationPath, backup.encrypted, backup.checksum)

                logger.info("Restore completed: $backupId -> $destinationPath")
                result.copy(conflictsResolved = conflictsResolved)
            } catch (e: Exception) {
                logger.error("Restore failed", e)
                RestoreResult(
                    success = false,
                    message = "Restore failed: ${e.message}"
                )
            }
        }
    }

    /**
     * Restore to a specific version
     */
    suspend fun restoreToVersion(
        backupId: String,
        versionNumber: Int,
        destinationPath: String,
        conflictResolution: ConflictResolution = ConflictResolution.OVERWRITE
    ): RestoreResult {
        return withContext(Dispatchers.IO) {
            try {
                // In a full implementation, we would reconstruct the file state at the specific version
                // For now, we restore the latest backup
                restore(backupId, destinationPath, conflictResolution)
            } catch (e: Exception) {
                logger.error("Restore to version failed", e)
                RestoreResult(
                    success = false,
                    message = "Restore to version failed: ${e.message}"
                )
            }
        }
    }

    /**
     * Verify a restore operation
     */
    suspend fun verifyRestore(backupId: String, restoredPath: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val backup = backupService.getBackupMetadata(backupId) ?: return@withContext false
                val restoredFile = File(restoredPath)

                if (!restoredFile.exists()) {
                    logger.error("Restored file does not exist: $restoredPath")
                    return@withContext false
                }

                // Calculate checksum of restored file
                val checksum = restoredFile.inputStream().use { stream ->
                    encryptionService.calculateChecksum(stream)
                }

                val isValid = checksum == backup.checksum
                if (isValid) {
                    logger.info("Restore verification successful: $backupId")
                } else {
                    logger.error("Restore verification failed: checksum mismatch")
                }

                isValid
            } catch (e: Exception) {
                logger.error("Restore verification failed", e)
                false
            }
        }
    }

    private suspend fun restoreToPath(
        backupPath: String,
        destinationPath: String,
        encrypted: Boolean,
        expectedChecksum: String
    ): RestoreResult {
        return try {
            // Download from storage
            var dataStream = storageProvider.download(backupPath)
                ?: return RestoreResult(
                    success = false,
                    message = "Failed to download backup data"
                )

            // Decrypt if necessary
            if (encrypted) {
                dataStream = encryptionService.decrypt(dataStream)
            }

            // Write to destination
            val destinationFile = File(destinationPath)
            var bytesRestored = 0L

            FileOutputStream(destinationFile).use { output ->
                val buffer = ByteArray(8192)
                var read: Int

                while (dataStream.read(buffer).also { read = it } != -1) {
                    output.write(buffer, 0, read)
                    bytesRestored += read
                }
            }

            // Verify checksum
            val actualChecksum = destinationFile.inputStream().use { stream ->
                encryptionService.calculateChecksum(stream)
            }

            if (actualChecksum != expectedChecksum) {
                logger.error("Checksum mismatch after restore")
                destinationFile.delete()
                return RestoreResult(
                    success = false,
                    message = "Checksum verification failed"
                )
            }

            RestoreResult(
                success = true,
                message = "Restore completed successfully",
                bytesRestored = bytesRestored,
                timestamp = Instant.now()
            )
        } catch (e: Exception) {
            logger.error("Failed to restore to path: $destinationPath", e)
            RestoreResult(
                success = false,
                message = "Failed to restore: ${e.message}"
            )
        }
    }

    private fun generateUniqueFileName(originalPath: String): String {
        val file = File(originalPath)
        val parent = file.parent ?: ""
        val name = file.nameWithoutExtension
        val extension = file.extension
        var counter = 1

        var newPath: String
        do {
            newPath = if (extension.isNotEmpty()) {
                "$parent/$name-restored-$counter.$extension"
            } else {
                "$parent/$name-restored-$counter"
            }
            counter++
        } while (File(newPath).exists())

        return newPath
    }
}
