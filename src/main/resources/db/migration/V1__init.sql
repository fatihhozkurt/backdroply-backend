CREATE TABLE IF NOT EXISTS users (
    id BIGSERIAL PRIMARY KEY,
    google_sub VARCHAR(128) UNIQUE NOT NULL,
    email VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    language VARCHAR(8) NOT NULL DEFAULT 'tr',
    token_balance INTEGER NOT NULL DEFAULT 5,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_login_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE IF NOT EXISTS jobs (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    media_type VARCHAR(16) NOT NULL,
    input_name VARCHAR(255) NOT NULL,
    output_name VARCHAR(255),
    quality VARCHAR(16) NOT NULL,
    token_cost INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL,
    engine_job_id VARCHAR(64),
    qc_suspect_frames INTEGER,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS purchase_requests (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    pack_code VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    amount_try NUMERIC(12,2) NOT NULL,
    token_amount INTEGER NOT NULL,
    provider_reference VARCHAR(128),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
