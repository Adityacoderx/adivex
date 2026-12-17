-- ADIVEX Day 5
-- Payment failure detection and incident deduplication

BEGIN;

-- Add support for missing payments
ALTER TABLE public.incidents
DROP CONSTRAINT IF EXISTS incidents_failure_type_check;

ALTER TABLE public.incidents
ADD CONSTRAINT incidents_failure_type_check
CHECK (
    failure_type IN (
        'PAYMENT_TIMEOUT',
        'DUPLICATE_PAYMENT',
        'MISSING_PAYMENT',
        'DATABASE_CONNECTION_EXHAUSTION',
        'HIGH_CPU_USAGE',
        'SERVICE_UNAVAILABLE'
    )
);

-- Prevent duplicate active incidents
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_incident
ON public.incidents (service_name, failure_type)
WHERE status IN ('OPEN', 'INVESTIGATING');

COMMIT;