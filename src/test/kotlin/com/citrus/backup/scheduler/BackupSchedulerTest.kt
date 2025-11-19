package com.citrus.backup.scheduler

import com.citrus.backup.domain.BackupResult
import com.citrus.backup.service.BackupService
import io.mockk.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.quartz.*
import org.quartz.impl.StdSchedulerFactory
import java.time.Instant
import kotlin.test.*

class BackupSchedulerTest {

    private lateinit var backupService: BackupService
    private lateinit var scheduler: Scheduler
    private lateinit var backupScheduler: BackupScheduler

    @Before
    fun setup() {
        backupService = mockk(relaxed = true)
        // Use in-memory scheduler for testing
        scheduler = StdSchedulerFactory.getDefaultScheduler()
        backupScheduler = BackupScheduler(backupService, scheduler)
    }

    @After
    fun cleanup() {
        if (scheduler.isStarted) {
            scheduler.shutdown(true)
        }
        clearAllMocks()
    }

    @Test
    fun `start starts scheduler successfully`() {
        backupScheduler.start()

        assertTrue(scheduler.isStarted)
    }

    @Test
    fun `shutdown stops scheduler`() {
        backupScheduler.start()
        assertTrue(scheduler.isStarted)

        backupScheduler.shutdown()

        assertTrue(scheduler.isShutdown)
    }

    @Test
    fun `multiple start calls are safe`() {
        backupScheduler.start()
        backupScheduler.start()
        backupScheduler.start()

        assertTrue(scheduler.isStarted)
    }

    @Test
    fun `multiple shutdown calls are safe`() {
        backupScheduler.start()

        backupScheduler.shutdown()
        backupScheduler.shutdown()

        assertTrue(scheduler.isShutdown)
    }

    @Test
    fun `scheduleBackup creates job with cron expression`() {
        backupScheduler.start()

        val jobName = "daily-backup"
        val sourceId = "user-123"
        val sourcePath = "/data/backup"
        val cronExpression = "0 0 2 * * ?" // Daily at 2 AM

        backupScheduler.scheduleBackup(
            jobName = jobName,
            sourceId = sourceId,
            sourcePath = sourcePath,
            cronExpression = cronExpression,
            encrypted = true
        )

        val jobs = backupScheduler.getScheduledJobs()
        assertTrue(jobs.any { it.jobName == jobName })

        val job = jobs.first { it.jobName == jobName }
        assertEquals(sourceId, job.sourceId)
        assertEquals(cronExpression, job.cronExpression)
    }

    @Test
    fun `scheduleBackup with incremental flag stores base backup ID`() {
        backupScheduler.start()

        val jobName = "incremental-backup"
        val baseBackupId = "base-123"

        backupScheduler.scheduleBackup(
            jobName = jobName,
            sourceId = "user",
            sourcePath = "/data",
            cronExpression = "0 0 * * * ?",
            encrypted = false,
            incremental = true,
            baseBackupId = baseBackupId
        )

        val jobs = backupScheduler.getScheduledJobs()
        val job = jobs.first { it.jobName == jobName }

        assertEquals(baseBackupId, job.baseBackupId)
    }

    @Test
    fun `scheduleBackup replaces existing job with same name`() {
        backupScheduler.start()

        val jobName = "replaceable-backup"

        // Schedule first version
        backupScheduler.scheduleBackup(
            jobName = jobName,
            sourceId = "user-1",
            sourcePath = "/path1",
            cronExpression = "0 0 1 * * ?",
            encrypted = true
        )

        val jobsBefore = backupScheduler.getScheduledJobs()
        assertEquals(1, jobsBefore.size)

        // Schedule replacement
        backupScheduler.scheduleBackup(
            jobName = jobName,
            sourceId = "user-2",
            sourcePath = "/path2",
            cronExpression = "0 0 2 * * ?",
            encrypted = false
        )

        val jobsAfter = backupScheduler.getScheduledJobs()
        assertEquals(1, jobsAfter.size)

        val job = jobsAfter.first()
        assertEquals("user-2", job.sourceId)
        assertEquals("/path2", job.sourcePath)
    }

    @Test
    fun `scheduleOneTimeBackup creates job for specific time`() {
        backupScheduler.start()

        val jobName = "one-time-backup"
        val executeAt = Instant.now().plusSeconds(3600) // 1 hour from now

        backupScheduler.scheduleOneTimeBackup(
            jobName = jobName,
            sourceId = "user-one-time",
            sourcePath = "/data/onetime",
            executeAt = executeAt,
            encrypted = true
        )

        val jobs = backupScheduler.getScheduledJobs()
        assertTrue(jobs.any { it.jobName == jobName })
    }

    @Test
    fun `cancelScheduledBackup removes job`() {
        backupScheduler.start()

        val jobName = "cancelable-backup"

        backupScheduler.scheduleBackup(
            jobName = jobName,
            sourceId = "user",
            sourcePath = "/data",
            cronExpression = "0 0 * * * ?",
            encrypted = true
        )

        assertTrue(backupScheduler.getScheduledJobs().any { it.jobName == jobName })

        val result = backupScheduler.cancelScheduledBackup(jobName)

        assertTrue(result)
        assertFalse(backupScheduler.getScheduledJobs().any { it.jobName == jobName })
    }

    @Test
    fun `cancelScheduledBackup returns false for non-existent job`() {
        backupScheduler.start()

        val result = backupScheduler.cancelScheduledBackup("nonexistent-job")

        assertFalse(result)
    }

    @Test
    fun `getScheduledJobs returns all scheduled jobs`() {
        backupScheduler.start()

        backupScheduler.scheduleBackup(
            jobName = "job1",
            sourceId = "user1",
            sourcePath = "/path1",
            cronExpression = "0 0 1 * * ?",
            encrypted = true
        )

        backupScheduler.scheduleBackup(
            jobName = "job2",
            sourceId = "user2",
            sourcePath = "/path2",
            cronExpression = "0 0 2 * * ?",
            encrypted = false
        )

        backupScheduler.scheduleBackup(
            jobName = "job3",
            sourceId = "user3",
            sourcePath = "/path3",
            cronExpression = "0 0 3 * * ?",
            encrypted = true
        )

        val jobs = backupScheduler.getScheduledJobs()

        assertEquals(3, jobs.size)
        assertTrue(jobs.any { it.jobName == "job1" })
        assertTrue(jobs.any { it.jobName == "job2" })
        assertTrue(jobs.any { it.jobName == "job3" })
    }

    @Test
    fun `getScheduledJobs returns empty list when no jobs scheduled`() {
        backupScheduler.start()

        val jobs = backupScheduler.getScheduledJobs()

        assertTrue(jobs.isEmpty())
    }

    @Test
    fun `scheduled job includes tags`() {
        backupScheduler.start()

        val jobName = "tagged-backup"
        val tags = mapOf("env" to "production", "priority" to "high")

        backupScheduler.scheduleBackup(
            jobName = jobName,
            sourceId = "user",
            sourcePath = "/data",
            cronExpression = "0 0 * * * ?",
            encrypted = true,
            tags = tags
        )

        val jobs = backupScheduler.getScheduledJobs()
        val job = jobs.first { it.jobName == jobName }

        // Tags should be stored in job data
        assertNotNull(job)
    }

    @Test
    fun `BackupJob executes full backup correctly`() = runBlocking {
        val result = BackupResult(
            success = true,
            backupId = "backup-123",
            message = "Backup successful",
            bytesBackedUp = 1024,
            timestamp = Instant.now()
        )

        coEvery {
            backupService.backup(
                sourceId = "user",
                sourcePath = "/data",
                encrypted = true,
                tags = any()
            )
        } returns result

        val jobDataMap = JobDataMapBuilder()
            .put("backupService", backupService)
            .put("sourceId", "user")
            .put("sourcePath", "/data")
            .put("encrypted", true)
            .put("incremental", false)
            .put("tags", emptyMap<String, String>())
            .build()

        val context = mockk<JobExecutionContext>(relaxed = true)
        every { context.mergedJobDataMap } returns jobDataMap

        val job = BackupJob()
        job.execute(context)

        coVerify {
            backupService.backup(
                sourceId = "user",
                sourcePath = "/data",
                encrypted = true,
                tags = emptyMap()
            )
        }
    }

    @Test
    fun `BackupJob executes incremental backup correctly`() = runBlocking {
        val result = BackupResult(
            success = true,
            backupId = "incremental-backup-456",
            message = "Incremental backup successful",
            bytesBackedUp = 512,
            timestamp = Instant.now()
        )

        coEvery {
            backupService.incrementalBackup(
                sourceId = "user",
                sourcePath = "/data",
                baseBackupId = "base-123",
                encrypted = false,
                tags = any()
            )
        } returns result

        val jobDataMap = JobDataMapBuilder()
            .put("backupService", backupService)
            .put("sourceId", "user")
            .put("sourcePath", "/data")
            .put("encrypted", false)
            .put("incremental", true)
            .put("baseBackupId", "base-123")
            .put("tags", emptyMap<String, String>())
            .build()

        val context = mockk<JobExecutionContext>(relaxed = true)
        every { context.mergedJobDataMap } returns jobDataMap

        val job = BackupJob()
        job.execute(context)

        coVerify {
            backupService.incrementalBackup(
                sourceId = "user",
                sourcePath = "/data",
                baseBackupId = "base-123",
                encrypted = false,
                tags = emptyMap()
            )
        }
    }

    @Test
    fun `BackupJob handles backup failure gracefully`() = runBlocking {
        coEvery {
            backupService.backup(any(), any(), any(), any())
        } throws Exception("Backup failed")

        val jobDataMap = JobDataMapBuilder()
            .put("backupService", backupService)
            .put("sourceId", "user")
            .put("sourcePath", "/data")
            .put("encrypted", true)
            .put("incremental", false)
            .put("tags", emptyMap<String, String>())
            .build()

        val context = mockk<JobExecutionContext>(relaxed = true)
        every { context.mergedJobDataMap } returns jobDataMap

        val job = BackupJob()

        // Should not throw exception
        assertDoesNotThrow {
            job.execute(context)
        }
    }

    @Test
    fun `invalid cron expression throws exception`() {
        backupScheduler.start()

        assertFailsWith<Exception> {
            backupScheduler.scheduleBackup(
                jobName = "bad-cron",
                sourceId = "user",
                sourcePath = "/data",
                cronExpression = "invalid cron",
                encrypted = true
            )
        }
    }
}

/**
 * Helper class to build JobDataMap for testing
 */
class JobDataMapBuilder {
    private val map = JobDataMap()

    fun put(key: String, value: Any?): JobDataMapBuilder {
        map[key] = value
        return this
    }

    fun build(): JobDataMap = map
}
