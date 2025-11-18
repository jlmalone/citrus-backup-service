package com.citrus.backup.storage

import java.io.InputStream

/**
 * Interface for cloud storage providers
 */
interface StorageProvider {
    /**
     * Upload data to storage
     */
    suspend fun upload(key: String, data: InputStream, metadata: Map<String, String> = emptyMap()): Boolean

    /**
     * Download data from storage
     */
    suspend fun download(key: String): InputStream?

    /**
     * Delete object from storage
     */
    suspend fun delete(key: String): Boolean

    /**
     * Check if object exists
     */
    suspend fun exists(key: String): Boolean

    /**
     * List objects with prefix
     */
    suspend fun list(prefix: String): List<StorageObject>

    /**
     * Get object metadata
     */
    suspend fun getMetadata(key: String): Map<String, String>?

    /**
     * Copy object
     */
    suspend fun copy(sourceKey: String, destinationKey: String): Boolean
}

/**
 * Represents a storage object
 */
data class StorageObject(
    val key: String,
    val size: Long,
    val lastModified: Long,
    val etag: String?
)
