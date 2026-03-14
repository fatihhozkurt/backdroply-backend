# Backdroply Backend

Spring Boot API for auth, token wallet, job orchestration, payment hooks, and media history.

## Scope

- Google OAuth login verification (web + mobile)
- JWT auth (cookie for web, bearer token for mobile)
- Token wallet and token spending rules
- Job lifecycle + engine communication
- Billing intent and webhook handling
- Optional S3/MinIO output persistence (My Media)
- Account deletion and privacy-related endpoints
- Public support/contact endpoint with KVKK channel metadata
- RabbitMQ-backed async media queue (`queued -> processing -> success/failed`)
- At-rest PII protection (hashed identity keys + encrypted sensitive profile/support fields)

## Database Migration (Liquibase)

Liquibase is enabled in runtime config:

- `src/main/resources/application.yml`
- `src/main/resources/db/changelog/db.changelog-master.yaml`

Underlying SQL change sets:

- `src/main/resources/db/migration/V1__init.sql`
- `src/main/resources/db/migration/V2__jobs_concurrency_and_storage.sql`
- `src/main/resources/db/migration/V3__deleted_identities.sql`
- `src/main/resources/db/migration/V4__billing_provider_reference_unique.sql`
- `src/main/resources/db/migration/V5__webhook_event_log.sql`
- `src/main/resources/db/migration/V6__user_pro_until.sql`
- `src/main/resources/db/migration/V7__support_requests.sql`
- `src/main/resources/db/migration/V8__jobs_async_queue_columns.sql`
- `src/main/resources/db/migration/V9__user_token_version.sql`
- `src/main/resources/db/migration/V10__sensitive_data_hardening.sql`

## Local Development

Requirements:

- Java 21+
- PostgreSQL 16+ (or Docker)

Run:

```bash
mvn spring-boot:run
```

## Test

```bash
mvn test
```

## Main Environment Variables

- `SPRING_DATASOURCE_URL`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`
- `APP_JWT_SECRET`
- `APP_GOOGLE_CLIENT_ID`
- `APP_ENGINE_BASE_URL`
- `APP_ENGINE_SHARED_TOKEN`
- `APP_ENGINE_PROCESS_TIMEOUT_SEC` (default: `900`)
- `APP_ENGINE_PREWARM_ON_STARTUP` / `APP_ENGINE_PREWARM_QUALITY`
- `APP_MAX_IN_FLIGHT_PROCESS_JOBS` (global backend bulkhead, default: `64`)
- `APP_IN_FLIGHT_ACQUIRE_TIMEOUT_MS` (bulkhead wait timeout, default: `250`)
- `APP_STORAGE_ENABLED` and storage credentials when enabled
- `APP_STORAGE_AUTO_CREATE_BUCKET` (default: `true`, auto-creates missing bucket in MinIO/S3-compatible setups)
- `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME`, `SPRING_RABBITMQ_PASSWORD`, `SPRING_RABBITMQ_VIRTUAL_HOST`
- `APP_QUEUE_ENABLED`, `APP_QUEUE_NAME`, `APP_QUEUE_EXCHANGE`, `APP_QUEUE_ROUTING_KEY`
- `APP_QUEUE_PREFETCH`, `APP_QUEUE_CONSUMERS`, `APP_QUEUE_MAX_DEPTH`
- `APP_QUEUE_ETA_SECONDS_IMAGE`, `APP_QUEUE_ETA_SECONDS_VIDEO`
- `APP_STRICT_STARTUP` (`true` in deploy environments for fail-fast config validation)
- `APP_PRIVACY_DELETION_PEPPER`
- `APP_PRIVACY_PII_KEY` (PII encryption key, plain or base64)
- `APP_SUPPORT_EMAIL`, `APP_SUPPORT_KVKK_EMAIL`, `APP_SUPPORT_PHONE`, `APP_SUPPORT_KEP`
- `APP_SUPPORT_RESPONSE_SLA_HOURS`, `APP_SUPPORT_DATA_DELETION_URL`

Note: At-rest PII encryption is enabled when `APP_PRIVACY_PII_KEY` is configured. In strict mode this key is mandatory.

## Strict Startup Gate (Production)

When `APP_STRICT_STARTUP=true`, backend refuses to start if critical config is unsafe/missing:

- Weak or placeholder JWT secret
- Non-HTTPS or localhost allowed origins
- Missing/placeholder Google client id
- Weak engine shared token
- Weak privacy peppers/keys (`APP_PRIVACY_DELETION_PEPPER`, `APP_PRIVACY_PII_KEY`)
- Missing payment keys/webhook secret or non-HTTPS payment base URL
- Queue enabled with storage disabled

## Async Media API Flow

- `POST /api/v1/media/image` or `POST /api/v1/media/video` submits a job and returns queued/processing status.
- `GET /api/v1/media/jobs/{jobId}/status` returns live status (`queued`, `processing`, `success`, `failed`) with ETA and queue position.
- `GET /api/v1/media/jobs/{jobId}/download` is available only after `success`.
