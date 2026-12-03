ALTER TABLE pet_weight_log
    ADD COLUMN IF NOT EXISTS visit_uuid VARCHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS uq_pet_weight_log_visit_uuid
    ON pet_weight_log (visit_uuid);
