CREATE TABLE IF NOT EXISTS messaging_rate_cards (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    channel VARCHAR(16) NOT NULL UNIQUE,
    unit_rate NUMERIC(12, 4) NOT NULL,
    included_monthly INTEGER NOT NULL DEFAULT 0,
    segment_size INTEGER NOT NULL DEFAULT 1,
    pack_credits INTEGER NOT NULL,
    pack_price_ex_tax NUMERIC(12, 2) NOT NULL,
    tax_percent NUMERIC(6, 3) NOT NULL
);

CREATE TABLE IF NOT EXISTS messaging_settings (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    tenant_type VARCHAR(16) NOT NULL,
    tenant_id BIGINT NOT NULL,
    paused BOOLEAN NOT NULL DEFAULT FALSE,
    automations_json TEXT,
    CONSTRAINT uk_messaging_settings_tenant UNIQUE (tenant_type, tenant_id)
);

CREATE TABLE IF NOT EXISTS messaging_wallets (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    tenant_type VARCHAR(16) NOT NULL,
    tenant_id BIGINT NOT NULL,
    channel VARCHAR(16) NOT NULL,
    available_credits BIGINT NOT NULL DEFAULT 0,
    reserved_credits BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_messaging_wallet_tenant_channel UNIQUE (tenant_type, tenant_id, channel)
);

CREATE TABLE IF NOT EXISTS messaging_credit_ledger (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    tenant_type VARCHAR(16) NOT NULL,
    tenant_id BIGINT NOT NULL,
    channel VARCHAR(16) NOT NULL,
    entry_type VARCHAR(24) NOT NULL,
    credit_delta BIGINT NOT NULL,
    message_uuid VARCHAR(36),
    reference_id VARCHAR(120),
    idempotency_key VARCHAR(140) NOT NULL,
    currency VARCHAR(3) DEFAULT 'INR',
    amount_ex_tax NUMERIC(12, 2),
    tax_amount NUMERIC(12, 2),
    CONSTRAINT uk_message_ledger_idem UNIQUE (tenant_type, tenant_id, channel, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_message_ledger_tenant_created
    ON messaging_credit_ledger (tenant_type, tenant_id, created_at);

CREATE TABLE IF NOT EXISTS messaging_purchases (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    uuid VARCHAR(36) NOT NULL UNIQUE,
    tenant_type VARCHAR(16) NOT NULL,
    tenant_id BIGINT NOT NULL,
    channel VARCHAR(16) NOT NULL,
    credits INTEGER NOT NULL,
    amount_ex_tax NUMERIC(12, 2) NOT NULL,
    tax_amount NUMERIC(12, 2) NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL,
    razorpay_order_id VARCHAR(100),
    razorpay_payment_id VARCHAR(100),
    status VARCHAR(16) NOT NULL DEFAULT 'CREATED',
    CONSTRAINT uk_message_purchase_order UNIQUE (razorpay_order_id),
    CONSTRAINT uk_message_purchase_payment UNIQUE (razorpay_payment_id)
);

CREATE TABLE IF NOT EXISTS messaging_audit_events (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    tenant_type VARCHAR(16) NOT NULL,
    tenant_id BIGINT NOT NULL,
    message_uuid VARCHAR(36),
    actor_email VARCHAR(240),
    action VARCHAR(32) NOT NULL,
    safe_detail VARCHAR(300)
);

CREATE INDEX IF NOT EXISTS idx_message_audit_tenant_created
    ON messaging_audit_events (tenant_type, tenant_id, created_at);

CREATE TABLE IF NOT EXISTS practice_messages (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    uuid VARCHAR(36) NOT NULL UNIQUE,
    tenant_type VARCHAR(16) NOT NULL,
    tenant_id BIGINT NOT NULL,
    channel VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    recipient TEXT NOT NULL,
    recipient_name VARCHAR(160),
    pet_name VARCHAR(160),
    subject VARCHAR(200),
    template_key VARCHAR(120),
    template_variables TEXT,
    email_body TEXT,
    message_body_snapshot TEXT,
    scheduled_at TIMESTAMP NOT NULL,
    sent_at TIMESTAMP,
    idempotency_key VARCHAR(100),
    provider_message_id VARCHAR(160),
    failure_code VARCHAR(80),
    attempts INTEGER NOT NULL DEFAULT 0,
    reserved_credits INTEGER NOT NULL DEFAULT 0,
    free_allowance_reserved BOOLEAN NOT NULL DEFAULT FALSE,
    automation_id VARCHAR(100),
    source_type VARCHAR(100),
    source_uuid VARCHAR(100),
    CONSTRAINT uk_practice_message_tenant_idem UNIQUE (tenant_type, tenant_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_practice_message_due
    ON practice_messages (status, scheduled_at);

CREATE INDEX IF NOT EXISTS idx_practice_message_tenant
    ON practice_messages (tenant_type, tenant_id, created_at);
