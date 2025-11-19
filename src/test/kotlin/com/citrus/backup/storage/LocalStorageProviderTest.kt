package com.citrus.backup.storage

import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.test.*

class LocalStorageProviderTest {

    private lateinit var tempDir: File
    private lateinit var provider: LocalStorageProvider

    @Before
    fun setup() {
        tempDir = createTempDir("local-storage-test")
        provider = LocalStorageProvider(tempDir.absolutePath)
    }

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `upload creates file and metadata`() {
        val key = "test/file.txt"
        val data = "Hello, World!".toByteArray()
        val metadata = mapOf("user" to "test", "size" to "13")

        provider.upload(key, ByteArrayInputStream(data), metadata)

        val file = File(tempDir, key)
        assertTrue(file.exists())
        assertContentEquals(data, file.readBytes())

        val metadataFile = File(tempDir, "$key.metadata")
        assertTrue(metadataFile.exists())
    }

    @Test
    fun `download returns file input stream`() {
        val key = "test/download.txt"
        val data = "Download test data".toByteArray()

        provider.upload(key, ByteArrayInputStream(data), emptyMap())

        val downloaded = provider.download(key)
        assertNotNull(downloaded)
        assertContentEquals(data, downloaded.readBytes())
    }

    @Test
    fun `download returns null for non-existent file`() {
        val result = provider.download("nonexistent/file.txt")
        assertNull(result)
    }

    @Test
    fun `delete removes file and metadata`() {
        val key = "test/delete.txt"
        provider.upload(key, ByteArrayInputStream("data".toByteArray()), mapOf("test" to "value"))

        val file = File(tempDir, key)
        val metadataFile = File(tempDir, "$key.metadata")

        assertTrue(file.exists())
        assertTrue(metadataFile.exists())

        val result = provider.delete(key)

        assertTrue(result)
        assertFalse(file.exists())
        assertFalse(metadataFile.exists())
    }

    @Test
    fun `delete returns false for non-existent file`() {
        val result = provider.delete("nonexistent.txt")
        assertFalse(result)
    }

    @Test
    fun `exists returns true for existing file`() {
        val key = "test/exists.txt"
        provider.upload(key, ByteArrayInputStream("data".toByteArray()), emptyMap())

        assertTrue(provider.exists(key))
    }

    @Test
    fun `exists returns false for non-existent file`() {
        assertFalse(provider.exists("nonexistent.txt"))
    }

    @Test
    fun `list returns files with prefix`() {
        provider.upload("backup/file1.txt", ByteArrayInputStream("1".toByteArray()), emptyMap())
        provider.upload("backup/file2.txt", ByteArrayInputStream("2".toByteArray()), emptyMap())
        provider.upload("other/file3.txt", ByteArrayInputStream("3".toByteArray()), emptyMap())

        val files = provider.list("backup/")

        assertEquals(2, files.size)
        assertTrue(files.contains("backup/file1.txt"))
        assertTrue(files.contains("backup/file2.txt"))
        assertFalse(files.contains("other/file3.txt"))
    }

    @Test
    fun `list filters out metadata files`() {
        provider.upload("test/file.txt", ByteArrayInputStream("data".toByteArray()), mapOf("key" to "value"))

        val files = provider.list("test/")

        assertEquals(1, files.size)
        assertTrue(files.contains("test/file.txt"))
        assertFalse(files.any { it.endsWith(".metadata") })
    }

    @Test
    fun `list returns empty list for non-existent prefix`() {
        val files = provider.list("nonexistent/")
        assertTrue(files.isEmpty())
    }

    @Test
    fun `getMetadata returns metadata map`() {
        val key = "test/metadata.txt"
        val metadata = mapOf("user" to "alice", "size" to "1024", "type" to "backup")

        provider.upload(key, ByteArrayInputStream("data".toByteArray()), metadata)

        val retrieved = provider.getMetadata(key)

        assertEquals(3, retrieved.size)
        assertEquals("alice", retrieved["user"])
        assertEquals("1024", retrieved["size"])
        assertEquals("backup", retrieved["type"])
    }

    @Test
    fun `getMetadata returns empty map for missing metadata`() {
        val key = "test/no-metadata.txt"
        File(tempDir, key).apply {
            parentFile.mkdirs()
            writeText("data")
        }

        val metadata = provider.getMetadata(key)

        assertTrue(metadata.isEmpty())
    }

    @Test
    fun `getMetadata returns empty map for non-existent file`() {
        val metadata = provider.getMetadata("nonexistent.txt")
        assertTrue(metadata.isEmpty())
    }

    @Test
    fun `copy duplicates file and metadata`() {
        val sourceKey = "source/file.txt"
        val destKey = "dest/file.txt"
        val data = "Copy test".toByteArray()
        val metadata = mapOf("original" to "true")

        provider.upload(sourceKey, ByteArrayInputStream(data), metadata)
        provider.copy(sourceKey, destKey)

        // Both files should exist
        assertTrue(provider.exists(sourceKey))
        assertTrue(provider.exists(destKey))

        // Content should match
        val sourceContent = provider.download(sourceKey)!!.readBytes()
        val destContent = provider.download(destKey)!!.readBytes()
        assertContentEquals(sourceContent, destContent)

        // Metadata should match
        val sourceMetadata = provider.getMetadata(sourceKey)
        val destMetadata = provider.getMetadata(destKey)
        assertEquals(sourceMetadata, destMetadata)
    }

    @Test
    fun `parent directories created on upload`() {
        val key = "deeply/nested/path/file.txt"
        provider.upload(key, ByteArrayInputStream("data".toByteArray()), emptyMap())

        val file = File(tempDir, key)
        assertTrue(file.exists())
        assertTrue(file.parentFile.exists())
    }

    @Test
    fun `handles empty file upload`() {
        val key = "empty.txt"
        provider.upload(key, ByteArrayInputStream(ByteArray(0)), emptyMap())

        assertTrue(provider.exists(key))
        val downloaded = provider.download(key)!!.readBytes()
        assertEquals(0, downloaded.size)
    }

    @Test
    fun `handles large file upload and download`() {
        val key = "large-file.bin"
        val largeData = ByteArray(1024 * 1024) { it.toByte() } // 1MB

        provider.upload(key, ByteArrayInputStream(largeData), emptyMap())

        val downloaded = provider.download(key)!!.readBytes()
        assertContentEquals(largeData, downloaded)
    }

    @Test
    fun `handles special characters in key`() {
        val key = "test/file with spaces & special!@#.txt"
        val data = "Special chars test".toByteArray()

        provider.upload(key, ByteArrayInputStream(data), emptyMap())

        assertTrue(provider.exists(key))
        val downloaded = provider.download(key)!!.readBytes()
        assertContentEquals(data, downloaded)
    }

    @Test
    fun `list with empty prefix returns all files`() {
        provider.upload("file1.txt", ByteArrayInputStream("1".toByteArray()), emptyMap())
        provider.upload("dir/file2.txt", ByteArrayInputStream("2".toByteArray()), emptyMap())

        val files = provider.list("")

        assertTrue(files.size >= 2)
        assertTrue(files.any { it == "file1.txt" })
        assertTrue(files.any { it == "dir/file2.txt" })
    }

    @Test
    fun `metadata persists across operations`() {
        val key = "persistent.txt"
        val metadata = mapOf("version" to "1", "author" to "test")

        provider.upload(key, ByteArrayInputStream("data".toByteArray()), metadata)

        // Retrieve metadata multiple times
        val meta1 = provider.getMetadata(key)
        val meta2 = provider.getMetadata(key)

        assertEquals(metadata, meta1)
        assertEquals(metadata, meta2)
    }
}
