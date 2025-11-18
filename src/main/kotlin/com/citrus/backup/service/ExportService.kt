package com.citrus.backup.service

import com.citrus.backup.domain.ExportFormat
import com.citrus.backup.domain.ExportRequest
import com.citrus.backup.encryption.EncryptionService
import com.citrus.backup.storage.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Service for exporting backups to various formats
 */
class ExportService(
    private val storageProvider: StorageProvider,
    private val encryptionService: EncryptionService,
    private val backupService: BackupService,
    private val versionHistoryService: VersionHistoryService
) {
    private val logger = LoggerFactory.getLogger(ExportService::class.java)
    private val json = Json { prettyPrint = true }

    /**
     * Export a backup to the specified format
     */
    suspend fun export(request: ExportRequest, outputPath: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val backup = backupService.getBackupMetadata(request.backupId)
                    ?: throw IllegalArgumentException("Backup not found: ${request.backupId}")

                when (request.format) {
                    ExportFormat.ZIP -> exportAsZip(backup.path, request, outputPath)
                    ExportFormat.TAR -> exportAsTar(backup.path, request, outputPath)
                    ExportFormat.RAW -> exportAsRaw(backup.path, request, outputPath)
                }
            } catch (e: Exception) {
                logger.error("Export failed", e)
                false
            }
        }
    }

    /**
     * Export as ZIP archive
     */
    private suspend fun exportAsZip(
        backupPath: String,
        request: ExportRequest,
        outputPath: String
    ): Boolean {
        return try {
            val outputFile = File(outputPath)
            outputFile.parentFile?.mkdirs()

            ZipOutputStream(FileOutputStream(outputFile)).use { zipOut ->
                // Add backup data
                val dataStream = storageProvider.download(backupPath)
                    ?: throw IOException("Failed to download backup data")

                zipOut.putNextEntry(ZipEntry("data"))
                dataStream.use { input ->
                    input.copyTo(zipOut)
                }
                zipOut.closeEntry()

                // Add metadata if requested
                if (request.includeMetadata) {
                    val backup = backupService.getBackupMetadata(request.backupId)
                    if (backup != null) {
                        val metadataJson = json.encodeToString(backup)
                        zipOut.putNextEntry(ZipEntry("metadata.json"))
                        zipOut.write(metadataJson.toByteArray())
                        zipOut.closeEntry()

                        // Add version history
                        val versions = versionHistoryService.getVersions(request.backupId)
                        if (versions.isNotEmpty()) {
                            val versionsJson = json.encodeToString(versions)
                            zipOut.putNextEntry(ZipEntry("versions.json"))
                            zipOut.write(versionsJson.toByteArray())
                            zipOut.closeEntry()
                        }
                    }
                }
            }

            logger.info("Exported backup as ZIP: ${request.backupId} -> $outputPath")
            true
        } catch (e: Exception) {
            logger.error("Failed to export as ZIP", e)
            false
        }
    }

    /**
     * Export as TAR archive
     */
    private suspend fun exportAsTar(
        backupPath: String,
        request: ExportRequest,
        outputPath: String
    ): Boolean {
        return try {
            // Simplified TAR export - in production, use Apache Commons Compress or similar
            // For now, we'll use a simple file copy approach
            val dataStream = storageProvider.download(backupPath)
                ?: throw IOException("Failed to download backup data")

            val outputFile = File(outputPath)
            outputFile.parentFile?.mkdirs()

            FileOutputStream(outputFile).use { output ->
                dataStream.use { input ->
                    input.copyTo(output)
                }
            }

            // Add metadata file alongside if requested
            if (request.includeMetadata) {
                val backup = backupService.getBackupMetadata(request.backupId)
                if (backup != null) {
                    val metadataFile = File(outputPath + ".metadata.json")
                    val metadataJson = json.encodeToString(backup)
                    metadataFile.writeText(metadataJson)
                }
            }

            logger.info("Exported backup as TAR: ${request.backupId} -> $outputPath")
            true
        } catch (e: Exception) {
            logger.error("Failed to export as TAR", e)
            false
        }
    }

    /**
     * Export as raw file
     */
    private suspend fun exportAsRaw(
        backupPath: String,
        request: ExportRequest,
        outputPath: String
    ): Boolean {
        return try {
            val dataStream = storageProvider.download(backupPath)
                ?: throw IOException("Failed to download backup data")

            val outputFile = File(outputPath)
            outputFile.parentFile?.mkdirs()

            FileOutputStream(outputFile).use { output ->
                dataStream.use { input ->
                    input.copyTo(output)
                }
            }

            // Add metadata file alongside if requested
            if (request.includeMetadata) {
                val backup = backupService.getBackupMetadata(request.backupId)
                if (backup != null) {
                    val metadataFile = File(outputPath + ".metadata.json")
                    val metadataJson = json.encodeToString(backup)
                    metadataFile.writeText(metadataJson)
                }
            }

            logger.info("Exported backup as RAW: ${request.backupId} -> $outputPath")
            true
        } catch (e: Exception) {
            logger.error("Failed to export as RAW", e)
            false
        }
    }

    /**
     * Export multiple backups
     */
    suspend fun exportMultiple(
        backupIds: List<String>,
        format: ExportFormat,
        outputDirectory: String
    ): Map<String, Boolean> {
        return withContext(Dispatchers.IO) {
            val results = mutableMapOf<String, Boolean>()

            for (backupId in backupIds) {
                val request = ExportRequest(
                    backupId = backupId,
                    format = format,
                    includeMetadata = true
                )

                val outputPath = "$outputDirectory/$backupId.${format.name.lowercase()}"
                results[backupId] = export(request, outputPath)
            }

            results
        }
    }

    /**
     * Get export size estimate
     */
    suspend fun getExportSize(backupId: String): Long {
        return try {
            val backup = backupService.getBackupMetadata(backupId)
            backup?.size ?: 0L
        } catch (e: Exception) {
            logger.error("Failed to get export size", e)
            0L
        }
    }
}
