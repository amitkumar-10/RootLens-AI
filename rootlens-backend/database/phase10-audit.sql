BEGIN;
CREATE TABLE IF NOT EXISTS approval_audit_events (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id uuid NOT NULL,
    incident_id uuid NOT NULL,
    approval_id uuid NOT NULL,
    action_title text NOT NULL,
    event_type text NOT NULL CHECK (event_type IN ('CREATED','APPROVED','REJECTED','SUPERSEDED')),
    actor_id uuid,
    reason text,
    occurred_at timestamptz,
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    origin text NOT NULL CHECK (origin IN ('LIVE','BACKFILL')),
    UNIQUE (approval_id,event_type)
);
CREATE INDEX IF NOT EXISTS ix_approval_events_scope
 ON approval_audit_events(project_id,incident_id,occurred_at DESC,event_id DESC);

CREATE OR REPLACE FUNCTION rootlens_record_approval() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE project_key uuid;
BEGIN
    IF TG_OP='UPDATE' AND OLD.state=NEW.state THEN RETURN NEW; END IF;
    SELECT project_id INTO STRICT project_key FROM incidents WHERE id=NEW.incident_id;
    IF TG_OP='INSERT' THEN
        INSERT INTO approval_audit_events(project_id,incident_id,approval_id,action_title,event_type,occurred_at,origin)
        VALUES(project_key,NEW.incident_id,NEW.id,NEW.recommendation->>'title','CREATED',NEW.created_at,'LIVE');
    END IF;
    IF NEW.state <> 'PENDING' THEN
        INSERT INTO approval_audit_events(project_id,incident_id,approval_id,action_title,event_type,
            actor_id,reason,occurred_at,origin)
        VALUES(project_key,NEW.incident_id,NEW.id,NEW.recommendation->>'title',NEW.state,
            NEW.decided_by,NEW.reason,coalesce(NEW.decided_at,clock_timestamp()),'LIVE');
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS rootlens_approval_audit ON incident_action_reviews;
CREATE TRIGGER rootlens_approval_audit AFTER INSERT OR UPDATE OF state ON incident_action_reviews
 FOR EACH ROW EXECUTE FUNCTION rootlens_record_approval();

INSERT INTO approval_audit_events(project_id,incident_id,approval_id,action_title,event_type,occurred_at,origin)
SELECT i.project_id,r.incident_id,r.id,r.recommendation->>'title','CREATED',r.created_at,'BACKFILL'
FROM incident_action_reviews r JOIN incidents i ON i.id=r.incident_id
ON CONFLICT (approval_id,event_type) DO NOTHING;
INSERT INTO approval_audit_events(project_id,incident_id,approval_id,action_title,event_type,actor_id,reason,occurred_at,origin)
SELECT i.project_id,r.incident_id,r.id,r.recommendation->>'title',r.state,r.decided_by,r.reason,r.decided_at,'BACKFILL'
FROM incident_action_reviews r JOIN incidents i ON i.id=r.incident_id WHERE r.state<>'PENDING'
ON CONFLICT (approval_id,event_type) DO NOTHING;
COMMIT;
