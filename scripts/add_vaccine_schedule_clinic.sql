ALTER TABLE pet_vaccine_schedule
    ADD COLUMN IF NOT EXISTS clinic_id BIGINT REFERENCES clinics(id);
