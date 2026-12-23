-- =============================================================================
-- Central Indian Veterinary Registry & Registration Verification (Stage 2)
-- Additive, backward-compatible PostgreSQL migration.
--
-- SAFETY NOTES:
--   1. Does NOT overwrite existing doctor_profiles.registration_number values.
--   2. Does NOT backfill registration_council_id on legacy doctor_profiles rows.
--   3. Preserves identical registration numbers across DIFFERENT councils.
--   4. Uniqueness locks ONLY confirmed 'MATCH' / 'VERIFIED' claims (never 'MANUAL_REVIEW_REQUIRED').
--   5. Registry records are NEVER physically deleted on sync disappearance.
--   6. Do NOT enable automated live MSVC sync until official permission is confirmed.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Reference table: Veterinary Councils (all 28 States + 8 UTs + VCI/IVPR)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS veterinary_councils (
    id                      BIGSERIAL PRIMARY KEY,
    council_code            VARCHAR(32)  NOT NULL UNIQUE,
    state_ut_code           VARCHAR(16)  NOT NULL,
    state_ut_name           VARCHAR(100) NOT NULL,
    council_name            VARCHAR(200) NOT NULL,
    official_website        VARCHAR(300),
    coverage_category       VARCHAR(1)   NOT NULL DEFAULT 'D',
    integration_enabled     BOOLEAN      NOT NULL DEFAULT FALSE,
    sync_mode               VARCHAR(32)  NOT NULL DEFAULT 'MANUAL_ONLY',
    sync_cron               VARCHAR(64),
    freshness_days          INTEGER      NOT NULL DEFAULT 45,
    reg_no_prefix           VARCHAR(20),
    reg_no_format_regex     VARCHAR(160),
    last_successful_sync_at TIMESTAMP,
    created_at              TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMP,
    is_active               BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_vet_councils_state_ut_code
    ON veterinary_councils (state_ut_code);

-- Idempotent seed of all Indian jurisdictions + VCI (IVPR).
-- NOTE: MH_MSVC starts with integration_enabled = FALSE and sync_mode = 'CSV_UPLOAD'
-- until the first authorized dataset is imported and verified by an administrator.
INSERT INTO veterinary_councils (
    council_code, state_ut_code, state_ut_name, council_name, official_website,
    coverage_category, integration_enabled, sync_mode, sync_cron, freshness_days,
    reg_no_prefix, reg_no_format_regex
) VALUES
    ('VCI_IVPR', 'IN', 'All India (National)', 'Veterinary Council of India (IVPR)', 'https://vci.dahd.gov.in', 'C', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('MH_MSVC',  'MH', 'Maharashtra', 'Maharashtra State Veterinary Council (MSVC)', 'https://msvc.maharashtra.gov.in', 'B', FALSE, 'CSV_UPLOAD', '0 0 2 * * SUN', 45, 'MSVC', '^MSVC\d+$'),
    ('KL_SVC',   'KL', 'Kerala', 'Kerala State Veterinary Council (KSVC)', 'https://ksvc.kerala.gov.in', 'B', FALSE, 'MANUAL_ONLY', NULL, 45, 'KSVC', NULL),
    ('GJ_VC',    'GJ', 'Gujarat', 'Gujarat Veterinary Council (GVC)', 'https://www.gvc.org.in', 'B', FALSE, 'MANUAL_ONLY', NULL, 45, 'GUJSVC', NULL),
    ('RJ_SVC',   'RJ', 'Rajasthan', 'Rajasthan State Veterinary Council (RSVC)', 'https://www.rajvetcouncil.in', 'C', FALSE, 'MANUAL_ONLY', NULL, 45, 'RSVC', NULL),
    ('KA_VC',    'KA', 'Karnataka', 'Karnataka Veterinary Council (KVC)', 'https://kvc.karnataka.gov.in', 'C', FALSE, 'MANUAL_ONLY', NULL, 45, 'KVC', NULL),
    ('TN_SVC',   'TN', 'Tamil Nadu', 'Tamil Nadu State Veterinary Council (TNSVC)', 'https://www.tnsvc.org', 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('UP_VC',    'UP', 'Uttar Pradesh', 'Uttar Pradesh Veterinary Council (UPVC)', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('AS_VC',    'AS', 'Assam', 'Assam Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('BR_VC',    'BR', 'Bihar', 'Bihar Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('HR_VC',    'HR', 'Haryana', 'Haryana Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('OD_VC',    'OD', 'Odisha', 'Odisha Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('PB_SVC',   'PB', 'Punjab', 'Punjab State Veterinary Council (PSVC)', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('UK_VC',    'UK', 'Uttarakhand', 'Uttarakhand State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('MZ_SVC',   'MZ', 'Mizoram', 'Mizoram State Veterinary Council', 'https://msvc.mizoram.gov.in', 'C', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('JH_VC',    'JH', 'Jharkhand', 'Jharkhand Veterinary Council', 'https://animalhusbandry.jharkhand.gov.in', 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('HP_SVC',   'HP', 'Himachal Pradesh', 'Himachal Pradesh State Veterinary Council', 'https://hpagrisnet.gov.in/Agrisnet/AnimalHusbandry/', 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('GA_SVC',   'GA', 'Goa', 'Goa State Veterinary Council', 'https://ahvs.goa.gov.in', 'C', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('MN_SVC',   'MN', 'Manipur', 'Manipur State Veterinary Council', 'https://vetymanipur.nic.in', 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('ML_SVC',   'ML', 'Meghalaya', 'Meghalaya State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('NL_SVC',   'NL', 'Nagaland', 'Nagaland State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('AP_SVC',   'AP', 'Andhra Pradesh', 'Andhra Pradesh State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('TS_SVC',   'TS', 'Telangana', 'Telangana State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('MP_SVC',   'MP', 'Madhya Pradesh', 'Madhya Pradesh State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('CG_SVC',   'CG', 'Chhattisgarh', 'Chhattisgarh State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('WB_VC',    'WB', 'West Bengal', 'West Bengal Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('TR_VC',    'TR', 'Tripura', 'Tripura Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('AR_SVC',   'AR', 'Arunachal Pradesh', 'Arunachal Pradesh State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('SK_SVC',   'SK', 'Sikkim', 'Sikkim State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('DL_VC',    'DL', 'Delhi (NCT)', 'Delhi Veterinary Council', 'https://development.delhi.gov.in', 'C', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('JK_VRT',   'JK', 'Jammu & Kashmir (UT)', 'J&K Veterinary Registration Tribunal', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('LA_AUTH',  'LA', 'Ladakh (UT)', 'Ladakh Veterinary Registration Authority (confirm via VCI)', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('PY_SVC',   'PY', 'Puducherry (UT)', 'Puducherry State Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('AN_VC',    'AN', 'Andaman & Nicobar (UT)', 'Andaman & Nicobar UT Veterinary Council', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('LD_VC',    'LD', 'Lakshadweep (UT)', 'Lakshadweep Veterinary Council / AH Dept', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('CH_AUTH',  'CH', 'Chandigarh (UT)', 'Chandigarh Veterinary Registration Authority (confirm via VCI)', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL),
    ('DN_AUTH',  'DN', 'Dadra & Nagar Haveli and Daman & Diu (UT)', 'DNH & DD Veterinary Registration Authority (confirm via VCI)', NULL, 'D', FALSE, 'MANUAL_ONLY', NULL, 45, NULL, NULL)
ON CONFLICT (council_code) DO NOTHING;

-- -----------------------------------------------------------------------------
-- 2. Central registry records (never physically deleted on sync disappearance)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS veterinary_registry_records (
    id                              BIGSERIAL PRIMARY KEY,
    council_id                      BIGINT       NOT NULL REFERENCES veterinary_councils (id),
    registration_number_raw         VARCHAR(100) NOT NULL,
    registration_number_normalized  VARCHAR(100) NOT NULL,
    registered_name_raw             VARCHAR(255) NOT NULL,
    registered_name_normalized      VARCHAR(255) NOT NULL,
    registration_category           VARCHAR(40),
    official_status_raw             VARCHAR(64),
    official_status_normalized      VARCHAR(32)  NOT NULL DEFAULT 'UNKNOWN',
    source_record_id                VARCHAR(64),
    present_in_latest_sync          BOOLEAN      NOT NULL DEFAULT TRUE,
    has_source_conflict             BOOLEAN      NOT NULL DEFAULT FALSE,
    conflict_details                TEXT,
    first_imported_at               TIMESTAMP    NOT NULL,
    last_seen_at                    TIMESTAMP    NOT NULL,
    last_source_verified_at         TIMESTAMP,
    last_change_detected_at         TIMESTAMP,
    created_at                      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMP,
    is_active                       BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_vet_registry_council_reg_norm UNIQUE (council_id, registration_number_normalized)
);

CREATE INDEX IF NOT EXISTS idx_vet_registry_council_name_norm
    ON veterinary_registry_records (council_id, registered_name_normalized);

CREATE INDEX IF NOT EXISTS idx_vet_registry_council_status_norm
    ON veterinary_registry_records (council_id, official_status_normalized);

-- -----------------------------------------------------------------------------
-- 3. Sync execution logs (includes junk-row skip counter)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS veterinary_registry_sync_runs (
    id                    BIGSERIAL PRIMARY KEY,
    council_id            BIGINT      NOT NULL REFERENCES veterinary_councils (id),
    trigger_type          VARCHAR(24) NOT NULL,
    triggered_by_user_id  BIGINT,
    status                VARCHAR(24) NOT NULL,
    started_at            TIMESTAMP   NOT NULL,
    completed_at          TIMESTAMP,
    records_fetched       INTEGER     NOT NULL DEFAULT 0,
    records_inserted      INTEGER     NOT NULL DEFAULT 0,
    records_updated       INTEGER     NOT NULL DEFAULT 0,
    records_unchanged     INTEGER     NOT NULL DEFAULT 0,
    records_missing       INTEGER     NOT NULL DEFAULT 0,
    records_conflicts     INTEGER     NOT NULL DEFAULT 0,
    records_skipped_junk  INTEGER     NOT NULL DEFAULT 0,
    error_summary         TEXT,
    created_at            TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP,
    is_active             BOOLEAN     NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_vet_sync_runs_council_started
    ON veterinary_registry_sync_runs (council_id, started_at DESC);

-- -----------------------------------------------------------------------------
-- 4. Append-only historical changes for registry records
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS veterinary_registry_record_history (
    id                     BIGSERIAL PRIMARY KEY,
    registry_record_id     BIGINT      NOT NULL REFERENCES veterinary_registry_records (id),
    sync_run_id            BIGINT REFERENCES veterinary_registry_sync_runs (id),
    change_type            VARCHAR(32) NOT NULL,
    previous_name_raw      VARCHAR(255),
    new_name_raw           VARCHAR(255),
    previous_status_raw    VARCHAR(64),
    new_status_raw         VARCHAR(64),
    previous_category      VARCHAR(40),
    new_category           VARCHAR(40),
    previous_present_flag  BOOLEAN,
    new_present_flag       BOOLEAN,
    details                TEXT,
    detected_at            TIMESTAMP   NOT NULL,
    created_at             TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMP,
    is_active              BOOLEAN     NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_vet_registry_history_record_detected
    ON veterinary_registry_record_history (registry_record_id, detected_at DESC);

-- -----------------------------------------------------------------------------
-- 5. Additive columns on doctor_profiles (all nullable for safe rollout)
-- -----------------------------------------------------------------------------
ALTER TABLE doctor_profiles
    ADD COLUMN IF NOT EXISTS registration_council_id                BIGINT REFERENCES veterinary_councils (id),
    ADD COLUMN IF NOT EXISTS registration_registry_record_id        BIGINT REFERENCES veterinary_registry_records (id),
    ADD COLUMN IF NOT EXISTS registration_number_normalized         VARCHAR(100),
    ADD COLUMN IF NOT EXISTS registered_display_name                VARCHAR(255),
    ADD COLUMN IF NOT EXISTS registration_verification_status       VARCHAR(40),
    ADD COLUMN IF NOT EXISTS registration_verification_source       VARCHAR(32),
    ADD COLUMN IF NOT EXISTS registration_verification_outcome_code VARCHAR(64),
    ADD COLUMN IF NOT EXISTS registration_source_name               VARCHAR(255),
    ADD COLUMN IF NOT EXISTS registration_submitted_name_snapshot   VARCHAR(255),
    ADD COLUMN IF NOT EXISTS registration_checked_at                TIMESTAMP,
    ADD COLUMN IF NOT EXISTS registration_verified_at               TIMESTAMP,
    ADD COLUMN IF NOT EXISTS registration_evidence_reference        VARCHAR(500),
    ADD COLUMN IF NOT EXISTS registration_decided_by_user_id        BIGINT,
    ADD COLUMN IF NOT EXISTS registration_decided_at                TIMESTAMP,
    ADD COLUMN IF NOT EXISTS registration_decision_reason           TEXT;

-- Remove old Phase 1 column-level index and any stale Hibernate enum CHECK constraint.
DROP INDEX IF EXISTS uk_doctor_profiles_msvc_reg_num_normalized;
ALTER TABLE doctor_profiles
    DROP CONSTRAINT IF EXISTS doctor_profiles_registration_verification_status_check;

CREATE INDEX IF NOT EXISTS idx_doctor_profiles_council_reg_norm
    ON doctor_profiles (registration_council_id, registration_number_normalized)
    WHERE registration_council_id IS NOT NULL
      AND registration_number_normalized IS NOT NULL;

-- -----------------------------------------------------------------------------
-- 6. Audit log for admin manual registration decisions
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS doctor_registration_decisions (
    id                       BIGSERIAL PRIMARY KEY,
    doctor_profile_id        BIGINT       NOT NULL REFERENCES doctor_profiles (id),
    actor_user_id            BIGINT       NOT NULL,
    decision                 VARCHAR(32)  NOT NULL,
    verification_status      VARCHAR(40)  NOT NULL,
    reason                   TEXT         NOT NULL,
    evidence_reference       VARCHAR(500) NOT NULL,
    registered_display_name  VARCHAR(255),
    created_at               TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMP,
    is_active                BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_doctor_reg_decisions_profile_created
    ON doctor_registration_decisions (doctor_profile_id, created_at DESC);

-- -----------------------------------------------------------------------------
-- 7. Pre-flight conflict audit queries (inspect results before enabling auto-verify)
-- -----------------------------------------------------------------------------
-- 7a. Duplicate active doctor_profiles per user_id (expected: 0 rows)
SELECT user_id, COUNT(*) AS profile_count, ARRAY_AGG(id ORDER BY id) AS doctor_profile_ids
FROM doctor_profiles
WHERE is_active = TRUE
GROUP BY user_id
HAVING COUNT(*) > 1;

-- 7b. Missing registration numbers on active profiles
SELECT COUNT(*) AS missing_registration_number_count
FROM doctor_profiles
WHERE is_active = TRUE
  AND (registration_number IS NULL OR BTRIM(registration_number) = '');

-- 7c. Potential raw registration_number duplicates across distinct users (all states)
SELECT UPPER(TRIM(REGEXP_REPLACE(registration_number, '\s+', ' ', 'g'))) AS normalized_raw,
       COUNT(DISTINCT user_id) AS distinct_users,
       ARRAY_AGG(id ORDER BY id) AS doctor_profile_ids,
       ARRAY_AGG(user_id ORDER BY id) AS user_ids
FROM doctor_profiles
WHERE is_active = TRUE
  AND registration_number IS NOT NULL
  AND BTRIM(registration_number) <> ''
GROUP BY UPPER(TRIM(REGEXP_REPLACE(registration_number, '\s+', ' ', 'g')))
HAVING COUNT(DISTINCT user_id) > 1;

-- 7d. Guarded scoped partial unique index on confirmed MATCH / VERIFIED claims ONLY.
--     MANUAL_REVIEW_REQUIRED is intentionally excluded so unresolved reviews never lock
--     the legitimate veterinarian at the database level.
DO $$
DECLARE
    conflict_count INTEGER;
BEGIN
    SELECT COUNT(*)
    INTO conflict_count
    FROM (
        SELECT registration_council_id, registration_number_normalized
        FROM doctor_profiles
        WHERE is_active = TRUE
          AND registration_council_id IS NOT NULL
          AND registration_number_normalized IS NOT NULL
          AND registration_verification_status IN ('MATCH', 'VERIFIED')
        GROUP BY registration_council_id, registration_number_normalized
        HAVING COUNT(*) > 1
    ) conflicts;

    IF conflict_count > 0 THEN
        RAISE EXCEPTION
            'Cannot create uk_doctor_profiles_council_reg_verified: found % conflicting (council_id, normalized_reg_no) group(s). Reconcile conflicts first.',
            conflict_count;
    END IF;

    EXECUTE $idx$
        CREATE UNIQUE INDEX IF NOT EXISTS uk_doctor_profiles_council_reg_verified
            ON doctor_profiles (registration_council_id, registration_number_normalized)
            WHERE registration_council_id IS NOT NULL
              AND registration_number_normalized IS NOT NULL
              AND registration_verification_status IN ('MATCH', 'VERIFIED')
              AND is_active = TRUE
    $idx$;
END $$;

-- =============================================================================
-- ROLLBACK STRATEGY (manual only — do NOT run automatically):
--   1. Disable flags: app.registry.scheduled-sync-enabled=false,
--      app.registry.msvc.source-enabled=false, app.registry.auto-verify-enabled=false.
--   2. Roll back backend JAR — all new tables and nullable columns are ignored safely.
--   3. Only if explicitly retiring the feature and after backup:
--      DROP INDEX IF EXISTS uk_doctor_profiles_council_reg_verified;
--      DROP TABLE IF EXISTS doctor_registration_decisions;
--      DROP TABLE IF EXISTS veterinary_registry_record_history;
--      DROP TABLE IF EXISTS veterinary_registry_sync_runs;
--      DROP TABLE IF EXISTS veterinary_registry_records;
--      DROP TABLE IF EXISTS veterinary_councils;
-- =============================================================================
