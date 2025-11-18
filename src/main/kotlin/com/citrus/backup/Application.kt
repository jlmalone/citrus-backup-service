package com.citrus.backup

import com.citrus.backup.api.backupRoutes
import com.citrus.backup.config.AppConfig
import com.citrus.backup.domain.StorageProvider as StorageProviderType
import com.citrus.backup.encryption.EncryptionService
import com.citrus.backup.scheduler.BackupJob
import com.citrus.backup.scheduler.BackupScheduler
import com.citrus.backup.service.BackupService
import com.citrus.backup.service.ExportService
import com.citrus.backup.service.RestoreService
import com.citrus.backup.service.VersionHistoryService
import com.citrus.backup.storage.GCSStorageProvider
import com.citrus.backup.storage.LocalStorageProvider
import com.citrus.backup.storage.S3StorageProvider
import com.citrus.backup.storage.StorageProvider
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.routing.*
import io.ktor.http.*
import kotlinx.serialization.json.Json
import org.slf4j.event.Level

fun main() {
    // Load configuration
    val config = AppConfig()

    // Initialize storage provider
    val storageProvider = createStorageProvider(config)

    // Initialize services
    val encryptionService = EncryptionService(config.encryption.encryptionKey)
    val versionHistoryService = VersionHistoryService(storageProvider)
    val backupService = BackupService(storageProvider, encryptionService, versionHistoryService)
    val restoreService = RestoreService(storageProvider, encryptionService, backupService)
    val exportService = ExportService(storageProvider, encryptionService, backupService, versionHistoryService)

    // Initialize scheduler
    val scheduler = if (config.scheduler.enabled) {
        BackupScheduler(backupService).also {
            BackupJob.backupService = backupService
            it.start()
        }
    } else null

    // Start server
    embeddedServer(Netty, port = config.server.port, host = config.server.host) {
        configureServer(backupService, restoreService, exportService, versionHistoryService)
    }.start(wait = true)

    // Shutdown hook
    Runtime.getRuntime().addShutdownHook(Thread {
        scheduler?.shutdown()
    })
}

fun Application.configureServer(
    backupService: BackupService,
    restoreService: RestoreService,
    exportService: ExportService,
    versionHistoryService: VersionHistoryService
) {
    // Install plugins
    install(ContentNegotiation) {
        json(Json {
            prettyPrint = true
            isLenient = true
            ignoreUnknownKeys = true
        })
    }

    install(CallLogging) {
        level = Level.INFO
        filter { call -> call.request.path().startsWith("/api") }
    }

    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        anyHost()
    }

    // Configure routing
    routing {
        backupRoutes(backupService, restoreService, exportService, versionHistoryService)

        get("/") {
            call.respondText("🍊 Citrus Backup Service - Running", ContentType.Text.Plain)
        }

        get("/health") {
            call.respondText("OK", ContentType.Text.Plain)
        }
    }
}

private fun createStorageProvider(config: AppConfig): StorageProvider {
    return when (config.storage.provider) {
        StorageProviderType.S3 -> {
            S3StorageProvider(
                bucketName = config.storage.s3.bucketName,
                region = config.storage.s3.region
            )
        }
        StorageProviderType.GCS -> {
            GCSStorageProvider(
                bucketName = config.storage.gcs.bucketName,
                projectId = config.storage.gcs.projectId.ifEmpty { null }
            )
        }
        StorageProviderType.LOCAL -> {
            LocalStorageProvider(
                basePath = config.storage.local.basePath
            )
        }
    }
}
