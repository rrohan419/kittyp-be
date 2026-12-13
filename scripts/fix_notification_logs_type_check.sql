-- PostgreSQL production migration for notification enum/check drift and ownership rows.
-- Run once before deploying the notification inbox code. ddl-auto=update does not refresh checks.
BEGIN;

-- Legacy partial rows are not addressable by the authenticated inbox contract.
DELETE FROM notification_logs WHERE user_id IS NULL;
DELETE FROM notification_preferences WHERE user_id IS NULL;
ALTER TABLE notification_logs ALTER COLUMN user_id SET NOT NULL;
ALTER TABLE notification_preferences ALTER COLUMN user_id SET NOT NULL;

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

ALTER TABLE notification_preferences DROP CONSTRAINT IF EXISTS notification_preferences_channel_check;
ALTER TABLE notification_preferences ADD CONSTRAINT notification_preferences_channel_check CHECK (
  (channel)::text = ANY ((ARRAY['IN_APP', 'PUSH', 'EMAIL', 'SMS', 'WHATSAPP'])::text[])
);

-- NULL pet_id represents the global preference. PostgreSQL UNIQUE constraints permit
-- multiple NULLs, so coalescing is required for a true upsert identity.
WITH duplicates AS (
  SELECT id, ROW_NUMBER() OVER (
    PARTITION BY user_id, channel, type, COALESCE(pet_id, -1)
    ORDER BY updated_at DESC NULLS LAST, id DESC
  ) AS row_number
  FROM notification_preferences
)
DELETE FROM notification_preferences preference
USING duplicates
WHERE preference.id = duplicates.id AND duplicates.row_number > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uk_notification_preferences_identity
ON notification_preferences (
  user_id, channel, type, COALESCE(pet_id, -1)
);

CREATE INDEX IF NOT EXISTS idx_notification_logs_user_inbox
ON notification_logs (user_id, is_active, sent_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_notification_logs_user_unread
ON notification_logs (user_id, is_active, read_at);

COMMIT;
