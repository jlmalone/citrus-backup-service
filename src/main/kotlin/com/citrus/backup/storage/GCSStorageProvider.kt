package com.citrus.backup.storage

import com.google.cloud.storage.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.channels.Channels

/**
 * Google Cloud Storage provider implementation
 */
class GCSStorageProvider(
    private val bucketName: String,
    private val projectId: String? = null
) : StorageProvider {
    private val logger = LoggerFactory.getLogger(GCSStorageProvider::class.java)
    private val storage: Storage = StorageOptions.newBuilder()
        .apply { projectId?.let { setProjectId(it) } }
        .build()
        .service

    override suspend fun upload(key: String, data: InputStream, metadata: Map<String, String>): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val blobInfo = BlobInfo.newBuilder(BlobId.of(bucketName, key))
                    .setMetadata(metadata)
                    .build()

                val bytes = data.readBytes()
                storage.create(blobInfo, bytes)
                logger.info("Uploaded object to GCS: gs://$bucketName/$key")
                true
            } catch (e: Exception) {
                logger.error("Failed to upload to GCS: $key", e)
                false
            }
        }
    }

    override suspend fun download(key: String): InputStream? {
        return withContext(Dispatchers.IO) {
            try {
                val blob = storage.get(BlobId.of(bucketName, key)) ?: return@withContext null
                val reader = blob.reader()
                val inputStream = Channels.newInputStream(reader)
                ByteArrayInputStream(inputStream.readBytes())
            } catch (e: Exception) {
                logger.error("Failed to download from GCS: $key", e)
                null
            }
        }
    }

    override suspend fun delete(key: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val result = storage.delete(BlobId.of(bucketName, key))
                if (result) {
                    logger.info("Deleted object from GCS: gs://$bucketName/$key")
                }
                result
            } catch (e: Exception) {
                logger.error("Failed to delete from GCS: $key", e)
                false
            }
        }
    }

    override suspend fun exists(key: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val blob = storage.get(BlobId.of(bucketName, key))
                blob != null && blob.exists()
            } catch (e: Exception) {
                logger.error("Error checking existence in GCS: $key", e)
                false
            }
        }
    }

    override suspend fun list(prefix: String): List<StorageObject> {
        return withContext(Dispatchers.IO) {
            try {
                val blobs = storage.list(
                    bucketName,
                    Storage.BlobListOption.prefix(prefix)
                )

                blobs.iterateAll().map { blob ->
                    StorageObject(
                        key = blob.name,
                        size = blob.size ?: 0,
                        lastModified = blob.updateTimeOffsetDateTime?.toEpochSecond() ?: 0,
                        etag = blob.etag
                    )
                }
            } catch (e: Exception) {
                logger.error("Failed to list objects in GCS with prefix: $prefix", e)
                emptyList()
            }
        }
    }

    override suspend fun getMetadata(key: String): Map<String, String>? {
        return withContext(Dispatchers.IO) {
            try {
                val blob = storage.get(BlobId.of(bucketName, key))
                blob?.metadata
            } catch (e: Exception) {
                logger.error("Failed to get metadata from GCS: $key", e)
                null
            }
        }
    }

    override suspend fun copy(sourceKey: String, destinationKey: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val source = BlobId.of(bucketName, sourceKey)
                val destination = BlobId.of(bucketName, destinationKey)
                storage.copy(
                    Storage.CopyRequest.newBuilder()
                        .setSource(source)
                        .setTarget(destination)
                        .build()
                ).result
                logger.info("Copied object in GCS: $sourceKey -> $destinationKey")
                true
            } catch (e: Exception) {
                logger.error("Failed to copy in GCS: $sourceKey -> $destinationKey", e)
                false
            }
        }
    }
}
