-- PostgreSQL migration for durable clinic daily digests.
-- Run before deploying code that writes the new notification enum values.
BEGIN;

ALTER TABLE notification_logs DROP CONSTRAINT IF EXISTS notification_logs_type_check;
ALTER TABLE notification_logs ADD CONSTRAINT notification_logs_type_check CHECK (
  (type)::text = ANY ((ARRAY[
    'MISSED_NUTRITION_LOG',
    'VACCINATION_DUE',
    'DEWORMING_DUE',
    'FOOD_REMINDER',
    'APPOINTMENT_REMINDER',
    'ORDER_STATUS_CHANGE',
    'NEW_MESSAGE',
    'WEEKLY_DIGEST',
    'CLINIC_DOCTOR_INVITE_RESPONSE',
    'CLINIC_VISIT_ASSIGNED',
    'INVOICE_SENT',
    'VACCINE_REMINDER',
    'CHECKUP_REMINDER',
    'PROMO_OFFER',
    'BOOKING_CREATED',
    'CLINIC_VACCINATION_DUE_DIGEST',
    'CLINIC_INVENTORY_EXPIRY_DIGEST',
    'CLINIC_INVENTORY_LOW_STOCK_DIGEST'
  ])::text[])
);

ALTER TABLE notification_preferences DROP CONSTRAINT IF EXISTS notification_preferences_type_check;
ALTER TABLE notification_preferences ADD CONSTRAINT notification_preferences_type_check CHECK (
  (type)::text = ANY ((ARRAY[
    'MISSED_NUTRITION_LOG',
    'VACCINATION_DUE',
    'DEWORMING_DUE',
    'FOOD_REMINDER',
    'APPOINTMENT_REMINDER',
    'ORDER_STATUS_CHANGE',
    'NEW_MESSAGE',
    'WEEKLY_DIGEST',
    'CLINIC_DOCTOR_INVITE_RESPONSE',
    'CLINIC_VISIT_ASSIGNED',
    'INVOICE_SENT',
    'VACCINE_REMINDER',
    'CHECKUP_REMINDER',
    'PROMO_OFFER',
    'BOOKING_CREATED',
    'CLINIC_VACCINATION_DUE_DIGEST',
    'CLINIC_INVENTORY_EXPIRY_DIGEST',
    'CLINIC_INVENTORY_LOW_STOCK_DIGEST'
  ])::text[])
);

-- IN_APP preferences are optional and default enabled when no row exists.
ALTER TABLE notification_preferences DROP CONSTRAINT IF EXISTS notification_preferences_channel_check;
ALTER TABLE notification_preferences ADD CONSTRAINT notification_preferences_channel_check CHECK (
  (channel)::text = ANY ((ARRAY['IN_APP', 'PUSH', 'EMAIL', 'SMS', 'WHATSAPP'])::text[])
);

CREATE TABLE IF NOT EXISTS notification_digest_deliveries (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id),
  clinic_id BIGINT NOT NULL REFERENCES clinics(id),
  type VARCHAR(50) NOT NULL,
  digest_date DATE NOT NULL,
  published_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL,
  updated_at TIMESTAMP,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  CONSTRAINT uk_notification_digest_daily UNIQUE (user_id, clinic_id, type, digest_date),
  CONSTRAINT notification_digest_deliveries_type_check CHECK (
    type IN (
      'CLINIC_VACCINATION_DUE_DIGEST',
      'CLINIC_INVENTORY_EXPIRY_DIGEST',
      'CLINIC_INVENTORY_LOW_STOCK_DIGEST'
    )
  )
);

CREATE INDEX IF NOT EXISTS idx_notification_digest_clinic_date
ON notification_digest_deliveries (clinic_id, digest_date);

COMMIT;
