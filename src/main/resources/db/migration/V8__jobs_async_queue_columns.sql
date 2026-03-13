ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS input_mime VARCHAR(120),
    ADD COLUMN IF NOT EXISTS input_size BIGINT,
    ADD COLUMN IF NOT EXISTS input_object_key VARCHAR(512),
    ADD COLUMN IF NOT EXISTS bg_color VARCHAR(40),
    ADD COLUMN IF NOT EXISTS keep_mask_data_url TEXT,
    ADD COLUMN IF NOT EXISTS erase_mask_data_url TEXT,
    ADD COLUMN IF NOT EXISTS token_refunded BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS token_committed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS watermark_applied BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    ADD COLUMN IF NOT EXISTS started_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS finished_at TIMESTAMP WITH TIME ZONE;

UPDATE jobs
SET status = 'PROCESSING'
WHERE status = 'IN_PROGRESS';

UPDATE jobs
SET updated_at = created_at
WHERE updated_at IS NULL;

DROP INDEX IF EXISTS uq_jobs_single_in_progress_per_media;

CREATE UNIQUE INDEX IF NOT EXISTS uq_jobs_single_active_per_media
    ON jobs (user_id, media_type)
    WHERE status IN ('QUEUED', 'PROCESSING', 'IN_PROGRESS');

CREATE INDEX IF NOT EXISTS idx_jobs_status_created_at
    ON jobs (status, created_at);

CREATE INDEX IF NOT EXISTS idx_jobs_status_updated_at
    ON jobs (status, updated_at);
