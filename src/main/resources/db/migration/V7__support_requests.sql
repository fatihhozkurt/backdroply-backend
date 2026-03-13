CREATE TABLE IF NOT EXISTS support_requests (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(255) NOT NULL,
    subject VARCHAR(180) NOT NULL,
    message TEXT NOT NULL,
    language VARCHAR(8) NOT NULL DEFAULT 'tr',
    source VARCHAR(32) NOT NULL DEFAULT 'web',
    client_ip VARCHAR(64),
    user_agent VARCHAR(512),
    status VARCHAR(24) NOT NULL DEFAULT 'received',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_support_requests_created_at ON support_requests (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_support_requests_email ON support_requests (email);
