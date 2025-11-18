package com.citrus.backup.api

import com.citrus.backup.domain.*
import com.citrus.backup.service.BackupService
import com.citrus.backup.service.ExportService
import com.citrus.backup.service.RestoreService
import com.citrus.backup.service.VersionHistoryService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable

/**
 * API routes for backup operations
 */
fun Route.backupRoutes(
    backupService: BackupService,
    restoreService: RestoreService,
    exportService: ExportService,
    versionHistoryService: VersionHistoryService
) {
    route("/api/backups") {

        // Create a new backup
        post {
            val request = call.receive<BackupRequest>()
            val result = backupService.backup(
                sourceId = request.sourceId,
                sourcePath = request.sourcePath,
                encrypted = request.encrypted,
                tags = request.tags
            )
            call.respond(HttpStatusCode.Created, result)
        }

        // Create an incremental backup
        post("/incremental") {
            val request = call.receive<IncrementalBackupRequest>()
            val result = backupService.incrementalBackup(
                sourceId = request.sourceId,
                sourcePath = request.sourcePath,
                baseBackupId = request.baseBackupId,
                encrypted = request.encrypted
            )
            call.respond(HttpStatusCode.Created, result)
        }

        // List all backups for a source
        get("/source/{sourceId}") {
            val sourceId = call.parameters["sourceId"] ?: return@get call.respond(
                HttpStatusCode.BadRequest,
                mapOf("error" to "Source ID is required")
            )
            val backups = backupService.listBackups(sourceId)
            call.respond(backups)
        }

        // Get backup metadata
        get("/{backupId}") {
            val backupId = call.parameters["backupId"] ?: return@get call.respond(
                HttpStatusCode.BadRequest,
                mapOf("error" to "Backup ID is required")
            )
            val backup = backupService.getBackupMetadata(backupId)
            if (backup != null) {
                call.respond(backup)
            } else {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to "Backup not found"))
            }
        }

        // Delete a backup
        delete("/{backupId}") {
            val backupId = call.parameters["backupId"] ?: return@delete call.respond(
                HttpStatusCode.BadRequest,
                mapOf("error" to "Backup ID is required")
            )
            val success = backupService.deleteBackup(backupId)
            if (success) {
                call.respond(HttpStatusCode.OK, mapOf("message" to "Backup deleted successfully"))
            } else {
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Failed to delete backup"))
            }
        }

        // Restore a backup
        post("/restore") {
            val request = call.receive<RestoreRequest>()
            val result = restoreService.restore(
                backupId = request.backupId,
                destinationPath = request.destinationPath,
                conflictResolution = request.conflictResolution
            )
            call.respond(result)
        }

        // Verify a restore
        post("/verify") {
            val request = call.receive<VerifyRequest>()
            val isValid = restoreService.verifyRestore(request.backupId, request.restoredPath)
            call.respond(mapOf("valid" to isValid))
        }

        // Export a backup
        post("/export") {
            val request = call.receive<ExportRequest>()
            val outputPath = "/tmp/exports/${request.backupId}.${request.format.name.lowercase()}"
            val success = exportService.export(request, outputPath)
            if (success) {
                call.respond(mapOf("message" to "Export successful", "path" to outputPath))
            } else {
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Export failed"))
            }
        }

        // Get version history
        get("/{backupId}/versions") {
            val backupId = call.parameters["backupId"] ?: return@get call.respond(
                HttpStatusCode.BadRequest,
                mapOf("error" to "Backup ID is required")
            )
            val versions = versionHistoryService.getVersions(backupId)
            call.respond(versions)
        }

        // Get specific version
        get("/versions/{versionId}") {
            val versionId = call.parameters["versionId"] ?: return@get call.respond(
                HttpStatusCode.BadRequest,
                mapOf("error" to "Version ID is required")
            )
            val version = versionHistoryService.getVersion(versionId)
            if (version != null) {
                call.respond(version)
            } else {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to "Version not found"))
            }
        }

        // Health check
        get("/health") {
            call.respond(mapOf("status" to "healthy", "service" to "citrus-backup-service"))
        }
    }
}

@Serializable
data class BackupRequest(
    val sourceId: String,
    val sourcePath: String,
    val encrypted: Boolean = true,
    val tags: Map<String, String> = emptyMap()
)

@Serializable
data class IncrementalBackupRequest(
    val sourceId: String,
    val sourcePath: String,
    val baseBackupId: String,
    val encrypted: Boolean = true
)

@Serializable
data class RestoreRequest(
    val backupId: String,
    val destinationPath: String,
    val conflictResolution: ConflictResolution = ConflictResolution.OVERWRITE
)

@Serializable
data class VerifyRequest(
    val backupId: String,
    val restoredPath: String
)
