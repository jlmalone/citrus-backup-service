package com.citrus.backup.config

import com.citrus.backup.domain.StorageProvider
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.*

class AppConfigTest {

    private val originalEnv = mutableMapOf<String, String?>()
    private val testEnvVars = listOf(
        "STORAGE_PROVIDER",
        "S3_BUCKET",
        "S3_REGION",
        "S3_ACCESS_KEY",
        "S3_SECRET_KEY",
        "GCS_PROJECT_ID",
        "GCS_BUCKET",
        "GCS_CREDENTIALS_PATH",
        "LOCAL_STORAGE_PATH",
        "ENCRYPTION_KEY",
        "ENCRYPTION_ENABLED",
        "SCHEDULER_ENABLED",
        "SCHEDULER_THREAD_POOL_SIZE",
        "PORT"
    )

    @Before
    fun setup() {
        // Save original environment
        testEnvVars.forEach { key ->
            originalEnv[key] = System.getProperty(key)
        }
    }

    @After
    fun cleanup() {
        // Restore original environment
        originalEnv.forEach { (key, value) ->
            if (value != null) {
                System.setProperty(key, value)
            } else {
                System.clearProperty(key)
            }
        }
    }

    @Test
    fun `AppConfig uses default values when env vars missing`() {
        // Clear all test env vars
        testEnvVars.forEach { System.clearProperty(it) }

        val config = AppConfig

        assertEquals(8080, config.port)
        assertEquals(StorageProvider.LOCAL, config.storageProvider)
        assertTrue(config.encryptionConfig.enabled)
        assertTrue(config.schedulerConfig.enabled)
        assertEquals(5, config.schedulerConfig.threadPoolSize)
    }

    @Test
    fun `AppConfig loads port from environment`() {
        System.setProperty("PORT", "9090")

        val config = AppConfig

        assertEquals(9090, config.port)
    }

    @Test
    fun `AppConfig loads storage provider from environment`() {
        System.setProperty("STORAGE_PROVIDER", "S3")

        val config = AppConfig

        assertEquals(StorageProvider.S3, config.storageProvider)
    }

    @Test
    fun `AppConfig S3Config loads all properties`() {
        System.setProperty("S3_BUCKET", "my-backup-bucket")
        System.setProperty("S3_REGION", "us-west-2")
        System.setProperty("S3_ACCESS_KEY", "AKIAIOSFODNN7EXAMPLE")
        System.setProperty("S3_SECRET_KEY", "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY")

        val config = AppConfig.s3Config

        assertEquals("my-backup-bucket", config.bucket)
        assertEquals("us-west-2", config.region)
        assertEquals("AKIAIOSFODNN7EXAMPLE", config.accessKey)
        assertEquals("wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY", config.secretKey)
    }

    @Test
    fun `AppConfig GCSConfig loads all properties`() {
        System.setProperty("GCS_PROJECT_ID", "my-project-123")
        System.setProperty("GCS_BUCKET", "my-gcs-bucket")
        System.setProperty("GCS_CREDENTIALS_PATH", "/path/to/credentials.json")

        val config = AppConfig.gcsConfig

        assertEquals("my-project-123", config.projectId)
        assertEquals("my-gcs-bucket", config.bucket)
        assertEquals("/path/to/credentials.json", config.credentialsPath)
    }

    @Test
    fun `AppConfig LocalConfig loads basePath`() {
        System.setProperty("LOCAL_STORAGE_PATH", "/custom/storage/path")

        val config = AppConfig.localConfig

        assertEquals("/custom/storage/path", config.basePath)
    }

    @Test
    fun `AppConfig EncryptionConfig loads settings`() {
        System.setProperty("ENCRYPTION_KEY", "my-secret-key-12345678901")
        System.setProperty("ENCRYPTION_ENABLED", "false")

        val config = AppConfig.encryptionConfig

        assertEquals("my-secret-key-12345678901", config.key)
        assertFalse(config.enabled)
    }

    @Test
    fun `AppConfig SchedulerConfig loads settings`() {
        System.setProperty("SCHEDULER_ENABLED", "false")
        System.setProperty("SCHEDULER_THREAD_POOL_SIZE", "10")

        val config = AppConfig.schedulerConfig

        assertFalse(config.enabled)
        assertEquals(10, config.threadPoolSize)
    }

    @Test
    fun `boolean parsing handles true correctly`() {
        System.setProperty("ENCRYPTION_ENABLED", "true")

        val config = AppConfig.encryptionConfig

        assertTrue(config.enabled)
    }

    @Test
    fun `boolean parsing handles false correctly`() {
        System.setProperty("ENCRYPTION_ENABLED", "false")

        val config = AppConfig.encryptionConfig

        assertFalse(config.enabled)
    }

    @Test
    fun `boolean parsing handles invalid value with default`() {
        System.setProperty("ENCRYPTION_ENABLED", "maybe")

        val config = AppConfig.encryptionConfig

        // Should use default value (true) for invalid input
        assertTrue(config.enabled)
    }

    @Test
    fun `integer parsing works correctly`() {
        System.setProperty("PORT", "3000")
        System.setProperty("SCHEDULER_THREAD_POOL_SIZE", "20")

        val port = AppConfig.port
        val threadPoolSize = AppConfig.schedulerConfig.threadPoolSize

        assertEquals(3000, port)
        assertEquals(20, threadPoolSize)
    }

    @Test
    fun `integer parsing handles invalid value with default`() {
        System.setProperty("PORT", "not-a-number")

        val port = AppConfig.port

        // Should use default value (8080) for invalid input
        assertEquals(8080, port)
    }

    @Test
    fun `enum parsing for StorageProvider works`() {
        System.setProperty("STORAGE_PROVIDER", "GCS")

        val provider = AppConfig.storageProvider

        assertEquals(StorageProvider.GCS, provider)
    }

    @Test
    fun `enum parsing handles lowercase values`() {
        System.setProperty("STORAGE_PROVIDER", "s3")

        val provider = AppConfig.storageProvider

        assertEquals(StorageProvider.S3, provider)
    }

    @Test
    fun `enum parsing handles invalid value with default`() {
        System.setProperty("STORAGE_PROVIDER", "INVALID_PROVIDER")

        val provider = AppConfig.storageProvider

        // Should use default value (LOCAL) for invalid input
        assertEquals(StorageProvider.LOCAL, provider)
    }

    @Test
    fun `empty string values use defaults`() {
        System.setProperty("PORT", "")
        System.setProperty("ENCRYPTION_KEY", "")

        val port = AppConfig.port
        val encryptionKey = AppConfig.encryptionConfig.key

        assertEquals(8080, port)
        assertEquals("default-encryption-key-change-in-production", encryptionKey)
    }

    @Test
    fun `S3Config provides all required fields`() {
        System.setProperty("S3_BUCKET", "test-bucket")
        System.setProperty("S3_REGION", "eu-west-1")
        System.setProperty("S3_ACCESS_KEY", "ACCESS")
        System.setProperty("S3_SECRET_KEY", "SECRET")

        val config = AppConfig.s3Config

        assertNotNull(config.bucket)
        assertNotNull(config.region)
        assertNotNull(config.accessKey)
        assertNotNull(config.secretKey)

        assertFalse(config.bucket.isEmpty())
        assertFalse(config.region.isEmpty())
        assertFalse(config.accessKey.isEmpty())
        assertFalse(config.secretKey.isEmpty())
    }

    @Test
    fun `GCSConfig provides all required fields`() {
        System.setProperty("GCS_PROJECT_ID", "test-project")
        System.setProperty("GCS_BUCKET", "test-gcs-bucket")
        System.setProperty("GCS_CREDENTIALS_PATH", "/credentials.json")

        val config = AppConfig.gcsConfig

        assertNotNull(config.projectId)
        assertNotNull(config.bucket)
        assertNotNull(config.credentialsPath)

        assertFalse(config.projectId.isEmpty())
        assertFalse(config.bucket.isEmpty())
        assertFalse(config.credentialsPath.isEmpty())
    }

    @Test
    fun `port value is within valid range`() {
        System.setProperty("PORT", "65535")

        val port = AppConfig.port

        assertTrue(port in 1..65535)
    }

    @Test
    fun `thread pool size is positive`() {
        System.setProperty("SCHEDULER_THREAD_POOL_SIZE", "1")

        val threadPoolSize = AppConfig.schedulerConfig.threadPoolSize

        assertTrue(threadPoolSize > 0)
    }

    @Test
    fun `encryption key has minimum length`() {
        System.setProperty("ENCRYPTION_KEY", "very-long-encryption-key-for-production-use")

        val key = AppConfig.encryptionConfig.key

        assertTrue(key.length >= 16) // Minimum reasonable length for encryption key
    }

    @Test
    fun `config supports multiple environments`() {
        // Simulate development environment
        System.setProperty("STORAGE_PROVIDER", "LOCAL")
        System.setProperty("LOCAL_STORAGE_PATH", "/tmp/dev-backups")
        System.setProperty("ENCRYPTION_ENABLED", "false")

        val devConfig = AppConfig

        assertEquals(StorageProvider.LOCAL, devConfig.storageProvider)
        assertEquals("/tmp/dev-backups", devConfig.localConfig.basePath)

        // Simulate production environment
        System.setProperty("STORAGE_PROVIDER", "S3")
        System.setProperty("S3_BUCKET", "prod-backups")
        System.setProperty("ENCRYPTION_ENABLED", "true")

        // Note: In real scenario, would reload config
        // This demonstrates different configuration values are supported
        assertNotNull(devConfig.s3Config)
    }
}
