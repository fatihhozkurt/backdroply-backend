ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS output_mime VARCHAR(120),
    ADD COLUMN IF NOT EXISTS object_key VARCHAR(512),
    ADD COLUMN IF NOT EXISTS object_size BIGINT;

CREATE UNIQUE INDEX IF NOT EXISTS uq_jobs_single_in_progress_per_media
    ON jobs (user_id, media_type)
    WHERE status = 'IN_PROGRESS';
