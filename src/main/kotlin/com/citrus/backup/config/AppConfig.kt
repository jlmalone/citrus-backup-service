package com.citrus.backup.config

import com.citrus.backup.domain.StorageProvider as StorageProviderType

/**
 * Application configuration
 */
data class AppConfig(
    val server: ServerConfig = ServerConfig(),
    val storage: StorageConfig = StorageConfig(),
    val encryption: EncryptionConfig = EncryptionConfig(),
    val scheduler: SchedulerConfig = SchedulerConfig()
)

data class ServerConfig(
    val host: String = getEnv("SERVER_HOST", "0.0.0.0"),
    val port: Int = getEnv("SERVER_PORT", "8080").toInt()
)

data class StorageConfig(
    val provider: StorageProviderType = StorageProviderType.valueOf(
        getEnv("STORAGE_PROVIDER", "LOCAL")
    ),
    val s3: S3Config = S3Config(),
    val gcs: GCSConfig = GCSConfig(),
    val local: LocalConfig = LocalConfig()
)

data class S3Config(
    val bucketName: String = getEnv("S3_BUCKET_NAME", "citrus-backups"),
    val region: String = getEnv("S3_REGION", "us-east-1"),
    val accessKeyId: String = getEnv("AWS_ACCESS_KEY_ID", ""),
    val secretAccessKey: String = getEnv("AWS_SECRET_ACCESS_KEY", "")
)

data class GCSConfig(
    val bucketName: String = getEnv("GCS_BUCKET_NAME", "citrus-backups"),
    val projectId: String = getEnv("GCS_PROJECT_ID", ""),
    val credentialsPath: String = getEnv("GCS_CREDENTIALS_PATH", "")
)

data class LocalConfig(
    val basePath: String = getEnv("LOCAL_STORAGE_PATH", "./backups")
)

data class EncryptionConfig(
    val encryptionKey: String = getEnv("ENCRYPTION_KEY", "default-encryption-key-change-me-in-production"),
    val enabled: Boolean = getEnv("ENCRYPTION_ENABLED", "true").toBoolean()
)

data class SchedulerConfig(
    val enabled: Boolean = getEnv("SCHEDULER_ENABLED", "true").toBoolean(),
    val defaultCronExpression: String = getEnv("DEFAULT_BACKUP_CRON", "0 0 2 * * ?") // 2 AM daily
)

private fun getEnv(key: String, default: String): String {
    return System.getenv(key) ?: default
}
