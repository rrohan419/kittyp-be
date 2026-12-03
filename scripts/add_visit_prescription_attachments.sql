CREATE TABLE IF NOT EXISTS visit_prescription_attachments (
    id BIGSERIAL PRIMARY KEY,
    uuid VARCHAR(64) NOT NULL UNIQUE,
    visit_id BIGINT NOT NULL REFERENCES visits(id),
    object_key VARCHAR(700) NOT NULL,
    page_number INTEGER NOT NULL,
    original_file_name VARCHAR(255),
    content_type VARCHAR(100) NOT NULL,
    original_size_bytes BIGINT NOT NULL,
    stored_size_bytes BIGINT NOT NULL,
    width INTEGER,
    height INTEGER,
    uploaded_by_user_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_visit_prescription_active_page
    ON visit_prescription_attachments(visit_id, page_number)
    WHERE is_active = TRUE;

CREATE INDEX IF NOT EXISTS idx_visit_prescription_visit
    ON visit_prescription_attachments(visit_id)
    WHERE is_active = TRUE;
