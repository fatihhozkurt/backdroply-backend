ALTER TABLE users
    ADD COLUMN IF NOT EXISTS google_sub_hash VARCHAR(64);

ALTER TABLE users
    ALTER COLUMN google_sub DROP NOT NULL;

ALTER TABLE users
    ALTER COLUMN email TYPE TEXT;

ALTER TABLE users
    ALTER COLUMN full_name TYPE TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_google_sub_hash
    ON users (google_sub_hash)
    WHERE google_sub_hash IS NOT NULL;

ALTER TABLE support_requests
    ALTER COLUMN name TYPE TEXT;

ALTER TABLE support_requests
    ALTER COLUMN email TYPE TEXT;

ALTER TABLE support_requests
    ALTER COLUMN subject TYPE TEXT;

ALTER TABLE support_requests
    ALTER COLUMN client_ip TYPE TEXT;

ALTER TABLE support_requests
    ALTER COLUMN user_agent TYPE TEXT;

ALTER TABLE support_requests
    ADD COLUMN IF NOT EXISTS email_hash VARCHAR(64);

DROP INDEX IF EXISTS idx_support_requests_email;

CREATE INDEX IF NOT EXISTS idx_support_requests_email_hash
    ON support_requests (email_hash);
