package com.citrus.backup.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Local file system storage provider implementation
 */
class LocalStorageProvider(
    private val basePath: String
) : StorageProvider {
    private val logger = LoggerFactory.getLogger(LocalStorageProvider::class.java)
    private val baseDir = File(basePath).apply {
        if (!exists()) {
            mkdirs()
        }
    }

    override suspend fun upload(key: String, data: InputStream, metadata: Map<String, String>): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val file = File(baseDir, key)
                file.parentFile?.mkdirs()

                data.use { input ->
                    file.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                // Store metadata in a separate file
                if (metadata.isNotEmpty()) {
                    val metadataFile = File(baseDir, "$key.metadata")
                    metadataFile.writeText(metadata.entries.joinToString("\n") { "${it.key}=${it.value}" })
                }

                logger.info("Uploaded object to local storage: ${file.absolutePath}")
                true
            } catch (e: Exception) {
                logger.error("Failed to upload to local storage: $key", e)
                false
            }
        }
    }

    override suspend fun download(key: String): InputStream? {
        return withContext(Dispatchers.IO) {
            try {
                val file = File(baseDir, key)
                if (file.exists() && file.isFile) {
                    FileInputStream(file)
                } else {
                    null
                }
            } catch (e: Exception) {
                logger.error("Failed to download from local storage: $key", e)
                null
            }
        }
    }

    override suspend fun delete(key: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val file = File(baseDir, key)
                val metadataFile = File(baseDir, "$key.metadata")

                val result = file.delete()
                metadataFile.delete() // Delete metadata if exists

                if (result) {
                    logger.info("Deleted object from local storage: ${file.absolutePath}")
                }
                result
            } catch (e: Exception) {
                logger.error("Failed to delete from local storage: $key", e)
                false
            }
        }
    }

    override suspend fun exists(key: String): Boolean {
        return withContext(Dispatchers.IO) {
            val file = File(baseDir, key)
            file.exists() && file.isFile
        }
    }

    override suspend fun list(prefix: String): List<StorageObject> {
        return withContext(Dispatchers.IO) {
            try {
                val prefixDir = File(baseDir, prefix)
                val searchDir = if (prefixDir.isDirectory) prefixDir else baseDir

                searchDir.walkTopDown()
                    .filter { it.isFile && !it.name.endsWith(".metadata") }
                    .filter { it.path.startsWith(File(baseDir, prefix).path) }
                    .map { file ->
                        val relativePath = file.relativeTo(baseDir).path
                        StorageObject(
                            key = relativePath,
                            size = file.length(),
                            lastModified = file.lastModified() / 1000,
                            etag = null
                        )
                    }
                    .toList()
            } catch (e: Exception) {
                logger.error("Failed to list objects in local storage with prefix: $prefix", e)
                emptyList()
            }
        }
    }

    override suspend fun getMetadata(key: String): Map<String, String>? {
        return withContext(Dispatchers.IO) {
            try {
                val metadataFile = File(baseDir, "$key.metadata")
                if (metadataFile.exists()) {
                    metadataFile.readLines()
                        .mapNotNull { line ->
                            val parts = line.split("=", limit = 2)
                            if (parts.size == 2) parts[0] to parts[1] else null
                        }
                        .toMap()
                } else {
                    emptyMap()
                }
            } catch (e: Exception) {
                logger.error("Failed to get metadata from local storage: $key", e)
                null
            }
        }
    }

    override suspend fun copy(sourceKey: String, destinationKey: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val sourceFile = File(baseDir, sourceKey)
                val destFile = File(baseDir, destinationKey)

                destFile.parentFile?.mkdirs()
                Files.copy(sourceFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING)

                // Copy metadata if exists
                val sourceMetadata = File(baseDir, "$sourceKey.metadata")
                if (sourceMetadata.exists()) {
                    val destMetadata = File(baseDir, "$destinationKey.metadata")
                    Files.copy(sourceMetadata.toPath(), destMetadata.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }

                logger.info("Copied object in local storage: $sourceKey -> $destinationKey")
                true
            } catch (e: Exception) {
                logger.error("Failed to copy in local storage: $sourceKey -> $destinationKey", e)
                false
            }
        }
    }
}
