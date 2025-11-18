package com.citrus.backup.scheduler

import com.citrus.backup.service.BackupService
import kotlinx.coroutines.runBlocking
import org.quartz.*
import org.quartz.impl.StdSchedulerFactory
import org.slf4j.LoggerFactory
import java.util.*

/**
 * Scheduler for automated backups
 */
class BackupScheduler(
    private val backupService: BackupService
) {
    private val logger = LoggerFactory.getLogger(BackupScheduler::class.java)
    private val scheduler: Scheduler = StdSchedulerFactory.getDefaultScheduler()
    private val scheduledJobs = mutableMapOf<String, JobKey>()

    fun start() {
        if (!scheduler.isStarted) {
            scheduler.start()
            logger.info("Backup scheduler started")
        }
    }

    fun shutdown() {
        if (!scheduler.isShutdown) {
            scheduler.shutdown()
            logger.info("Backup scheduler shutdown")
        }
    }

    /**
     * Schedule a recurring backup
     * @param jobId Unique identifier for this scheduled job
     * @param sourceId Source identifier
     * @param sourcePath Path to backup
     * @param cronExpression Cron expression for scheduling (e.g., "0 0 2 * * ?" for 2 AM daily)
     * @param encrypted Whether to encrypt the backup
     */
    fun scheduleBackup(
        jobId: String,
        sourceId: String,
        sourcePath: String,
        cronExpression: String,
        encrypted: Boolean = true,
        incremental: Boolean = false,
        baseBackupId: String? = null
    ) {
        try {
            val jobKey = JobKey.jobKey(jobId, "backup-jobs")

            // Remove existing job if it exists
            if (scheduler.checkExists(jobKey)) {
                scheduler.deleteJob(jobKey)
            }

            val job = JobBuilder.newJob(BackupJob::class.java)
                .withIdentity(jobKey)
                .usingJobData("sourceId", sourceId)
                .usingJobData("sourcePath", sourcePath)
                .usingJobData("encrypted", encrypted)
                .usingJobData("incremental", incremental)
                .apply {
                    if (baseBackupId != null) {
                        usingJobData("baseBackupId", baseBackupId)
                    }
                }
                .build()

            val trigger = TriggerBuilder.newTrigger()
                .withIdentity("trigger-$jobId", "backup-triggers")
                .withSchedule(CronScheduleBuilder.cronSchedule(cronExpression))
                .build()

            scheduler.scheduleJob(job, trigger)
            scheduledJobs[jobId] = jobKey

            logger.info("Scheduled backup job: $jobId with cron: $cronExpression")
        } catch (e: Exception) {
            logger.error("Failed to schedule backup job: $jobId", e)
        }
    }

    /**
     * Schedule a one-time backup
     */
    fun scheduleOneTimeBackup(
        jobId: String,
        sourceId: String,
        sourcePath: String,
        executeAt: Date,
        encrypted: Boolean = true
    ) {
        try {
            val jobKey = JobKey.jobKey(jobId, "backup-jobs")

            val job = JobBuilder.newJob(BackupJob::class.java)
                .withIdentity(jobKey)
                .usingJobData("sourceId", sourceId)
                .usingJobData("sourcePath", sourcePath)
                .usingJobData("encrypted", encrypted)
                .usingJobData("incremental", false)
                .build()

            val trigger = TriggerBuilder.newTrigger()
                .withIdentity("trigger-$jobId", "backup-triggers")
                .startAt(executeAt)
                .build()

            scheduler.scheduleJob(job, trigger)
            scheduledJobs[jobId] = jobKey

            logger.info("Scheduled one-time backup job: $jobId at $executeAt")
        } catch (e: Exception) {
            logger.error("Failed to schedule one-time backup job: $jobId", e)
        }
    }

    /**
     * Cancel a scheduled backup
     */
    fun cancelScheduledBackup(jobId: String): Boolean {
        return try {
            val jobKey = scheduledJobs[jobId]
            if (jobKey != null && scheduler.deleteJob(jobKey)) {
                scheduledJobs.remove(jobId)
                logger.info("Cancelled scheduled backup job: $jobId")
                true
            } else {
                false
            }
        } catch (e: Exception) {
            logger.error("Failed to cancel scheduled backup job: $jobId", e)
            false
        }
    }

    /**
     * Get all scheduled jobs
     */
    fun getScheduledJobs(): List<ScheduledJobInfo> {
        return scheduledJobs.map { (jobId, jobKey) ->
            val triggers = scheduler.getTriggersOfJob(jobKey)
            val nextFireTime = triggers.firstOrNull()?.nextFireTime

            ScheduledJobInfo(
                jobId = jobId,
                nextExecution = nextFireTime,
                status = if (scheduler.checkExists(jobKey)) "SCHEDULED" else "UNKNOWN"
            )
        }
    }

    companion object {
        fun setBackupService(backupService: BackupService) {
            BackupJob.backupService = backupService
        }
    }
}

/**
 * Quartz job for executing backups
 */
class BackupJob : Job {
    private val logger = LoggerFactory.getLogger(BackupJob::class.java)

    companion object {
        lateinit var backupService: BackupService
    }

    override fun execute(context: JobExecutionContext) {
        val dataMap = context.jobDetail.jobDataMap
        val sourceId = dataMap.getString("sourceId")
        val sourcePath = dataMap.getString("sourcePath")
        val encrypted = dataMap.getBoolean("encrypted")
        val incremental = dataMap.getBoolean("incremental")
        val baseBackupId = dataMap.getString("baseBackupId")

        logger.info("Executing scheduled backup: source=$sourceId, path=$sourcePath")

        runBlocking {
            try {
                val result = if (incremental && baseBackupId != null) {
                    backupService.incrementalBackup(
                        sourceId = sourceId,
                        sourcePath = sourcePath,
                        baseBackupId = baseBackupId,
                        encrypted = encrypted
                    )
                } else {
                    backupService.backup(
                        sourceId = sourceId,
                        sourcePath = sourcePath,
                        encrypted = encrypted,
                        tags = mapOf("scheduled" to "true", "timestamp" to System.currentTimeMillis().toString())
                    )
                }

                if (result.success) {
                    logger.info("Scheduled backup completed successfully: ${result.backupId}")
                } else {
                    logger.error("Scheduled backup failed: ${result.message}")
                }
            } catch (e: Exception) {
                logger.error("Error executing scheduled backup", e)
                throw JobExecutionException(e)
            }
        }
    }
}

data class ScheduledJobInfo(
    val jobId: String,
    val nextExecution: Date?,
    val status: String
)
