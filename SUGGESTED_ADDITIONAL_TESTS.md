# Suggested Additional Unit Tests

## 1. Scheduler Tests (BackupScheduler)
**Priority: HIGH** - Currently missing

### Tests to Add:
- `scheduler starts and stops correctly`
- `scheduled job executes at specified time`
- `cron expression parsed correctly`
- `scheduled job persists across scheduler restarts`
- `failed backup jobs are logged correctly`
- `concurrent scheduled jobs don't interfere`
- `scheduled job can be updated/rescheduled`
- `one-time job executes only once`
- `job execution with encryption enabled/disabled`
- `misfire handling (missed executions)`
- `timezone handling for scheduled backups`

## 2. S3 Storage Provider Tests
**Priority: HIGH** - Cloud storage is critical

### Tests to Add:
- `upload to S3 with correct bucket and key`
- `download from S3 returns correct data`
- `delete removes object from S3`
- `exists check uses headObject correctly`
- `list returns objects with prefix`
- `handles S3 service exceptions (NoSuchBucket, AccessDenied)`
- `handles network timeouts and retries`
- `metadata stored in S3 object metadata`
- `large file multipart upload handling`
- `copy operation between S3 objects`
- `pre-signed URL generation (if supported)`
- `server-side encryption configuration`

## 3. GCS Storage Provider Tests
**Priority: HIGH** - Cloud storage is critical

### Tests to Add:
- `upload to GCS with correct bucket and blob name`
- `download from GCS returns correct data`
- `delete removes blob from GCS`
- `exists check works correctly`
- `list returns blobs with prefix`
- `handles GCS exceptions (BucketNotFound, Forbidden)`
- `handles network issues gracefully`
- `metadata stored in blob metadata`
- `large file streaming upload`
- `copy operation between blobs`
- `blob versioning if enabled`

## 4. Application Integration Tests
**Priority: MEDIUM** - End-to-end testing

### Tests to Add:
- `application starts successfully with all dependencies`
- `health endpoint returns healthy status`
- `CORS configuration works correctly`
- `request logging captures all requests`
- `error responses formatted correctly`
- `authentication/authorization (if added)`
- `rate limiting (if added)`

## 5. Backup Service Additional Tests
**Priority: MEDIUM**

### Tests to Add:
- `concurrent backups from same source handled correctly`
- `backup with very long file path`
- `backup of directory vs single file`
- `backup with symbolic links handling`
- `backup progress tracking (if implemented)`
- `backup cancellation support`
- `backup resume after failure`
- `incremental backup with base backup from different source`
- `incremental backup detects renamed files`
- `backup with file permissions preserved`
- `backup with extended attributes`

## 6. Restore Service Additional Tests
**Priority: MEDIUM**

### Tests to Add:
- `restore to network path (if supported)`
- `restore with progress tracking`
- `restore cancellation`
- `restore multiple backups sequentially`
- `restore with insufficient disk space`
- `restore with file locked by another process`
- `restore preserves file timestamps`
- `restore preserves file permissions`
- `partial restore (specific files only)`
- `restore point-in-time from version history`

## 7. Export Service Additional Tests
**Priority: MEDIUM**

### Tests to Add:
- `export with compression level configuration`
- `export with password protection (ZIP)`
- `export with file name sanitization`
- `export estimates size correctly for large backups`
- `export handles insufficient disk space`
- `export progress tracking`
- `export cancellation`
- `export with custom metadata format`
- `export includes backup chain (full + incrementals)`

## 8. Encryption Service Additional Tests
**Priority: LOW** - Already well covered

### Tests to Add:
- `key rotation support`
- `multiple encryption algorithms (if supported)`
- `encryption with hardware acceleration`
- `key derivation from passphrase with salt`
- `encryption performance benchmarks`

## 9. Version History Service Additional Tests
**Priority: LOW** - Basic coverage exists

### Tests to Add:
- `version diff calculation`
- `version comparison between any two versions`
- `version pruning (delete old versions)`
- `version size calculation`
- `version metadata search/filtering`

## 10. Configuration Tests
**Priority: MEDIUM**

### Tests to Add:
- `AppConfig loads from environment variables`
- `AppConfig uses default values when env vars missing`
- `AppConfig validates required fields`
- `AppConfig handles invalid enum values`
- `AppConfig handles malformed numbers`
- `AppConfig supports multiple environments`

## 11. Model Serialization Tests
**Priority: LOW**

### Tests to Add:
- `all models serialize to JSON correctly`
- `all models deserialize from JSON correctly`
- `models handle null values correctly`
- `models with Instant timestamps serialize correctly`
- `enums serialize as strings`
- `nested objects serialize correctly`

## 12. Performance Tests
**Priority: LOW** - Run separately

### Tests to Add:
- `backup 1000 small files performance`
- `backup single 1GB file performance`
- `restore performance benchmarks`
- `concurrent backup performance (10 simultaneous)`
- `memory usage during large file backup`
- `storage provider operation latency`

## 13. Security Tests
**Priority: HIGH** - Important for production

### Tests to Add:
- `encrypted data cannot be decrypted without key`
- `checksum validation prevents data tampering`
- `path traversal protection in restore`
- `injection prevention in source/destination paths`
- `metadata doesn't leak sensitive information`
- `temporary files are securely deleted`
- `encryption key not logged or exposed`

## 14. Error Recovery Tests
**Priority: MEDIUM**

### Tests to Add:
- `backup recovers from temporary storage failure`
- `restore handles corrupted backup data gracefully`
- `service handles storage provider restart`
- `service handles encryption service failure`
- `graceful degradation when version history unavailable`
- `transaction rollback on partial failure`

## 15. Edge Case Tests
**Priority: MEDIUM**

### Tests to Add:
- `backup of empty file (0 bytes)`
- `backup of file with only whitespace`
- `backup of binary file with null bytes`
- `backup with Unicode characters in filename`
- `backup with emoji in file content`
- `restore to path with spaces and special characters`
- `list backups with pagination (large result sets)`
- `backup of sparse files`
- `backup during daylight saving time change`

## Summary

**Total Suggested Additional Tests: ~130 tests**

**Priority Breakdown:**
- HIGH priority: ~50 tests (Scheduler, Cloud Storage, Security)
- MEDIUM priority: ~60 tests (Integration, Additional Service Tests, Config)
- LOW priority: ~20 tests (Performance, Serialization)

**Recommended Implementation Order:**
1. Scheduler tests (currently missing, high priority)
2. S3 and GCS storage provider tests (critical for cloud deployment)
3. Security tests (important for production readiness)
4. Integration tests (validate end-to-end workflows)
5. Additional service tests (edge cases and error handling)
6. Configuration tests (ensure proper setup)
7. Performance and model tests (nice to have)
