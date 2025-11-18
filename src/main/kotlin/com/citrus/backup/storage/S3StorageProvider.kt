package com.citrus.backup.storage

import aws.sdk.kotlin.services.s3.S3Client
import aws.sdk.kotlin.services.s3.model.*
import aws.smithy.kotlin.runtime.content.ByteStream
import kotlinx.coroutines.flow.toList
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * AWS S3 storage provider implementation
 */
class S3StorageProvider(
    private val bucketName: String,
    private val region: String = "us-east-1"
) : StorageProvider {
    private val logger = LoggerFactory.getLogger(S3StorageProvider::class.java)
    private val s3Client = S3Client { this.region = this@S3StorageProvider.region }

    override suspend fun upload(key: String, data: InputStream, metadata: Map<String, String>): Boolean {
        return try {
            val bytes = data.readBytes()
            s3Client.putObject {
                bucket = bucketName
                this.key = key
                body = ByteStream.fromBytes(bytes)
                this.metadata = metadata
            }
            logger.info("Uploaded object to S3: s3://$bucketName/$key")
            true
        } catch (e: Exception) {
            logger.error("Failed to upload to S3: $key", e)
            false
        }
    }

    override suspend fun download(key: String): InputStream? {
        return try {
            val response = s3Client.getObject(GetObjectRequest {
                bucket = bucketName
                this.key = key
            }) { it.body?.toByteArray() }

            response?.let { ByteArrayInputStream(it) }
        } catch (e: Exception) {
            logger.error("Failed to download from S3: $key", e)
            null
        }
    }

    override suspend fun delete(key: String): Boolean {
        return try {
            s3Client.deleteObject {
                bucket = bucketName
                this.key = key
            }
            logger.info("Deleted object from S3: s3://$bucketName/$key")
            true
        } catch (e: Exception) {
            logger.error("Failed to delete from S3: $key", e)
            false
        }
    }

    override suspend fun exists(key: String): Boolean {
        return try {
            s3Client.headObject {
                bucket = bucketName
                this.key = key
            }
            true
        } catch (e: NoSuchKey) {
            false
        } catch (e: Exception) {
            logger.error("Error checking existence in S3: $key", e)
            false
        }
    }

    override suspend fun list(prefix: String): List<StorageObject> {
        return try {
            val response = s3Client.listObjectsV2 {
                bucket = bucketName
                this.prefix = prefix
            }

            response.contents?.map { obj ->
                StorageObject(
                    key = obj.key ?: "",
                    size = obj.size ?: 0,
                    lastModified = obj.lastModified?.epochSeconds ?: 0,
                    etag = obj.eTag
                )
            } ?: emptyList()
        } catch (e: Exception) {
            logger.error("Failed to list objects in S3 with prefix: $prefix", e)
            emptyList()
        }
    }

    override suspend fun getMetadata(key: String): Map<String, String>? {
        return try {
            val response = s3Client.headObject {
                bucket = bucketName
                this.key = key
            }
            response.metadata
        } catch (e: Exception) {
            logger.error("Failed to get metadata from S3: $key", e)
            null
        }
    }

    override suspend fun copy(sourceKey: String, destinationKey: String): Boolean {
        return try {
            s3Client.copyObject {
                sourceBucket = bucketName
                sourceKey = sourceKey
                destinationBucket = bucketName
                destinationKey = destinationKey
            }
            logger.info("Copied object in S3: $sourceKey -> $destinationKey")
            true
        } catch (e: Exception) {
            logger.error("Failed to copy in S3: $sourceKey -> $destinationKey", e)
            false
        }
    }

    fun close() {
        s3Client.close()
    }
}
