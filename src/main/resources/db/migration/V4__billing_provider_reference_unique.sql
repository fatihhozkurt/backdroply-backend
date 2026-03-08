CREATE UNIQUE INDEX IF NOT EXISTS uq_purchase_provider_reference
    ON purchase_requests (provider_reference)
    WHERE provider_reference IS NOT NULL;
