# 🍊 Citrus Backup Service

A robust, automated cloud backup and sync service with support for AWS S3, Google Cloud Storage, and local storage. Built with Kotlin and Ktor.

## Features

### Core Functionality
- **Automated Backups**: Schedule recurring backups with cron expressions
- **Manual Backup/Restore**: On-demand backup and restore operations
- **Incremental Sync**: Efficient incremental backups to save storage and bandwidth
- **Conflict Resolution**: Multiple strategies for handling restore conflicts (overwrite, keep existing, rename, merge)
- **Version History**: Track and manage multiple versions of backups
- **Data Export**: Export backups in multiple formats (ZIP, TAR, RAW)
- **Encryption at Rest**: AES-256-GCM encryption for secure data storage
- **Multi-Cloud Support**: Works with S3, Google Cloud Storage, or local filesystem

### Technical Features
- RESTful API with Ktor
- Kotlin coroutines for async operations
- Checksum verification for data integrity
- Quartz scheduler for automated backups
- Comprehensive logging and monitoring

## Quick Start

### Prerequisites
- Java 17 or higher
- Gradle 8.5+ (or use included wrapper)
- (Optional) Docker and Docker Compose

### Running with Docker

```bash
# Clone the repository
git clone <repository-url>
cd citrus-backup-service

# Configure environment variables
cp .env.example .env
# Edit .env with your configuration

# Start the service
docker-compose up -d

# View logs
docker-compose logs -f
```

### Running Locally

```bash
# Build the project
./gradlew build

# Run the application
./gradlew run

# Or build and run the JAR
./gradlew shadowJar
java -jar build/libs/citrus-backup-service-*-all.jar
```

## Configuration

Configure the service using environment variables:

### Server Configuration
- `SERVER_HOST`: Server host (default: 0.0.0.0)
- `SERVER_PORT`: Server port (default: 8080)

### Storage Configuration
- `STORAGE_PROVIDER`: Storage provider to use (S3, GCS, or LOCAL)

#### S3 Configuration
- `S3_BUCKET_NAME`: S3 bucket name
- `S3_REGION`: AWS region
- `AWS_ACCESS_KEY_ID`: AWS access key
- `AWS_SECRET_ACCESS_KEY`: AWS secret key

#### Google Cloud Storage Configuration
- `GCS_BUCKET_NAME`: GCS bucket name
- `GCS_PROJECT_ID`: GCP project ID
- `GCS_CREDENTIALS_PATH`: Path to service account credentials

#### Local Storage Configuration
- `LOCAL_STORAGE_PATH`: Path to local storage directory (default: ./backups)

### Encryption Configuration
- `ENCRYPTION_KEY`: Encryption key for data at rest (change in production!)
- `ENCRYPTION_ENABLED`: Enable/disable encryption (default: true)

### Scheduler Configuration
- `SCHEDULER_ENABLED`: Enable/disable automated backups (default: true)
- `DEFAULT_BACKUP_CRON`: Default cron expression (default: 0 0 2 * * ? - 2 AM daily)

## API Reference

### Create a Backup

```bash
POST /api/backups
Content-Type: application/json

{
  "sourceId": "my-app",
  "sourcePath": "/path/to/data",
  "encrypted": true,
  "tags": {
    "environment": "production",
    "application": "my-app"
  }
}
```

### Create an Incremental Backup

```bash
POST /api/backups/incremental
Content-Type: application/json

{
  "sourceId": "my-app",
  "sourcePath": "/path/to/data",
  "baseBackupId": "base-backup-uuid",
  "encrypted": true
}
```

### List Backups

```bash
GET /api/backups/source/{sourceId}
```

### Get Backup Details

```bash
GET /api/backups/{backupId}
```

### Restore a Backup

```bash
POST /api/backups/restore
Content-Type: application/json

{
  "backupId": "backup-uuid",
  "destinationPath": "/path/to/restore",
  "conflictResolution": "OVERWRITE"
}
```

Conflict resolution options:
- `OVERWRITE`: Overwrite existing files
- `KEEP_EXISTING`: Keep existing files
- `RENAME_NEW`: Rename restored files
- `MERGE`: Attempt to merge (for text files)

### Export a Backup

```bash
POST /api/backups/export
Content-Type: application/json

{
  "backupId": "backup-uuid",
  "format": "ZIP",
  "includeMetadata": true
}
```

Export formats: `ZIP`, `TAR`, `RAW`

### Get Version History

```bash
GET /api/backups/{backupId}/versions
```

### Delete a Backup

```bash
DELETE /api/backups/{backupId}
```

### Health Check

```bash
GET /health
GET /api/backups/health
```

## Scheduled Backups

The service includes a built-in scheduler for automated backups. You can schedule backups programmatically using the BackupScheduler class:

```kotlin
val scheduler = BackupScheduler(backupService)
scheduler.start()

// Schedule a daily backup at 2 AM
scheduler.scheduleBackup(
    jobId = "daily-backup",
    sourceId = "my-app",
    sourcePath = "/path/to/data",
    cronExpression = "0 0 2 * * ?",
    encrypted = true
)

// Schedule a one-time backup
scheduler.scheduleOneTimeBackup(
    jobId = "one-time-backup",
    sourceId = "my-app",
    sourcePath = "/path/to/data",
    executeAt = Date(System.currentTimeMillis() + 3600000), // 1 hour from now
    encrypted = true
)
```

## Architecture

```
┌─────────────────┐
│  Ktor REST API  │
└────────┬────────┘
         │
    ┌────┴────┐
    │ Services│
    ├─────────┤
    │ Backup  │
    │ Restore │
    │ Export  │
    │ Version │
    └────┬────┘
         │
    ┌────┴────────┐
    │  Storage    │
    │  Providers  │
    ├─────────────┤
    │ S3  │ GCS   │
    │     │ Local │
    └─────────────┘
```

### Key Components

- **Domain Models**: Core data structures (Backup, BackupMetadata, BackupVersion)
- **Storage Providers**: Abstraction layer for S3, GCS, and local storage
- **Encryption Service**: AES-256-GCM encryption for data at rest
- **Backup Service**: Core backup logic with incremental sync support
- **Restore Service**: Restore operations with conflict resolution
- **Export Service**: Multi-format export functionality
- **Version History Service**: Version tracking and management
- **Scheduler**: Quartz-based automated backup scheduling
- **API Layer**: Ktor REST endpoints

## Development

### Project Structure

```
src/
├── main/
│   ├── kotlin/com/citrus/backup/
│   │   ├── api/           # REST API endpoints
│   │   ├── config/        # Configuration
│   │   ├── domain/        # Domain models
│   │   ├── encryption/    # Encryption service
│   │   ├── scheduler/     # Backup scheduler
│   │   ├── service/       # Business logic
│   │   ├── storage/       # Storage providers
│   │   └── Application.kt # Main entry point
│   └── resources/
│       ├── application.conf
│       └── logback.xml
└── test/
    └── kotlin/
```

### Running Tests

```bash
./gradlew test
```

### Building

```bash
# Build JAR
./gradlew shadowJar

# Build Docker image
docker build -t citrus-backup-service .
```

## Security Considerations

- Always use strong encryption keys in production
- Rotate encryption keys periodically
- Use IAM roles for cloud storage access when possible
- Enable SSL/TLS for API endpoints in production
- Restrict API access with authentication/authorization
- Regularly update dependencies for security patches

## Performance Tips

- Use incremental backups for large datasets
- Configure appropriate cron schedules to avoid resource contention
- Monitor storage costs for cloud providers
- Use local storage for development and testing
- Enable compression for large backups (future enhancement)

## Troubleshooting

### Common Issues

**Service won't start**
- Check Java version (must be 17+)
- Verify environment variables are set correctly
- Check logs in `logs/citrus-backup-service.log`

**Backups failing**
- Verify storage credentials are correct
- Check source path exists and is accessible
- Ensure sufficient storage space
- Review encryption key configuration

**Restore failures**
- Verify backup ID is correct
- Check destination path is writable
- Review conflict resolution strategy
- Ensure backup is not corrupted (checksum verification)

## License

Part of the Citrus Enterprise Platform.

## Contributing

Contributions are welcome! Please submit pull requests or issues on the repository.
