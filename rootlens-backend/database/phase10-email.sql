BEGIN;
CREATE TABLE IF NOT EXISTS incident_email_outbox (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    incident_id uuid NOT NULL REFERENCES incidents(id) ON DELETE CASCADE,
    owner_id uuid NOT NULL,
    event_type text NOT NULL CHECK (event_type IN ('DETECTED','COMPLETED','FAILED')),
    state text NOT NULL DEFAULT 'QUEUED' CHECK (state IN ('QUEUED','SENDING','ACCEPTED','FAILED','SKIPPED')),
    attempts int NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    due_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    claim_id uuid,
    message_id text,
    accepted_at timestamptz,
    UNIQUE (incident_id,event_type)
);
CREATE INDEX IF NOT EXISTS ix_email_due ON incident_email_outbox(due_at,id)
    WHERE state IN ('QUEUED','SENDING');

CREATE OR REPLACE FUNCTION rootlens_queue_email() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE kind text;
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'OPEN' OR NEW.recovered_at IS NOT NULL
            OR NEW.investigation_status <> 'PENDING' THEN RETURN NEW; END IF;
        kind := 'DETECTED';
    ELSIF NEW.investigation_status = 'COMPLETED' AND NEW.investigation_report IS NOT NULL
          AND (OLD.investigation_status IS DISTINCT FROM NEW.investigation_status
               OR OLD.investigation_report IS NULL) THEN
        kind := 'COMPLETED';
    ELSIF NEW.investigation_status = 'FAILED' AND NEW.next_retry_at IS NULL
          AND (OLD.investigation_status IS DISTINCT FROM NEW.investigation_status
               OR OLD.next_retry_at IS NOT NULL) THEN
        kind := 'FAILED';
    ELSE
        RETURN NEW;
    END IF;
    INSERT INTO incident_email_outbox(incident_id,owner_id,event_type)
    SELECT NEW.id, p.owner_id, kind FROM projects p
    WHERE p.id = NEW.project_id AND p.status = 'ACTIVE'
    ON CONFLICT (incident_id,event_type) DO NOTHING;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS rootlens_email_event ON incidents;
CREATE TRIGGER rootlens_email_event AFTER INSERT OR UPDATE OF
    investigation_status, investigation_report, next_retry_at ON incidents
    FOR EACH ROW EXECUTE FUNCTION rootlens_queue_email();
COMMIT;
