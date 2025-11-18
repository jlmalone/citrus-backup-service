package com.citrus.backup.domain

import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * Represents a backup entry
 */
@Serializable
data class Backup(
    val id: String,
    val name: String,
    val path: String,
    @Serializable(with = InstantSerializer::class)
    val createdAt: Instant,
    val size: Long,
    val checksum: String,
    val encrypted: Boolean,
    val compressed: Boolean,
    val metadata: BackupMetadata
)

/**
 * Metadata for a backup
 */
@Serializable
data class BackupMetadata(
    val sourceId: String,
    val sourcePath: String,
    val version: Int,
    @Serializable(with = InstantSerializer::class)
    val timestamp: Instant,
    val tags: Map<String, String> = emptyMap(),
    val incrementalBase: String? = null, // Reference to base backup for incremental
    val contentType: String = "application/octet-stream"
)

/**
 * Represents a version in the backup history
 */
@Serializable
data class BackupVersion(
    val versionId: String,
    val backupId: String,
    val versionNumber: Int,
    @Serializable(with = InstantSerializer::class)
    val timestamp: Instant,
    val size: Long,
    val changes: List<FileChange>,
    val isIncremental: Boolean
)

/**
 * Represents a file change in an incremental backup
 */
@Serializable
data class FileChange(
    val path: String,
    val changeType: ChangeType,
    val checksum: String?,
    val size: Long
)

enum class ChangeType {
    ADDED,
    MODIFIED,
    DELETED
}

/**
 * Result of a backup operation
 */
@Serializable
data class BackupResult(
    val success: Boolean,
    val backupId: String?,
    val message: String,
    val bytesBackedUp: Long = 0,
    @Serializable(with = InstantSerializer::class)
    val timestamp: Instant = Instant.now()
)

/**
 * Result of a restore operation
 */
@Serializable
data class RestoreResult(
    val success: Boolean,
    val message: String,
    val bytesRestored: Long = 0,
    val conflictsResolved: Int = 0,
    @Serializable(with = InstantSerializer::class)
    val timestamp: Instant = Instant.now()
)

/**
 * Conflict resolution strategy
 */
enum class ConflictResolution {
    OVERWRITE,      // Overwrite existing files
    KEEP_EXISTING,  // Keep existing files
    RENAME_NEW,     // Rename restored files
    MERGE           // Attempt to merge (for text files)
}

/**
 * Export format
 */
enum class ExportFormat {
    TAR,
    ZIP,
    RAW
}

/**
 * Export request
 */
@Serializable
data class ExportRequest(
    val backupId: String,
    val format: ExportFormat,
    val includeMetadata: Boolean = true,
    val versionId: String? = null
)

/**
 * Storage provider type
 */
enum class StorageProvider {
    S3,
    GCS,
    LOCAL
}
