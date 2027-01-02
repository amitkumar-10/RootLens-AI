-- Temporary tables shadow the live tables for this session only.
BEGIN;
SET LOCAL search_path = pg_temp, public;
CREATE TEMP TABLE projects (id uuid, owner_id uuid, status text);
CREATE TEMP TABLE incidents (id uuid, project_id uuid, status text, recovered_at timestamptz,
 investigation_status text, investigation_report text, next_retry_at timestamptz);
CREATE TEMP TABLE incident_email_outbox (incident_id uuid, owner_id uuid, event_type text,
 UNIQUE(incident_id,event_type));
CREATE TRIGGER test_event AFTER INSERT OR UPDATE ON pg_temp.incidents
 FOR EACH ROW EXECUTE FUNCTION public.rootlens_queue_email();
DO $$
DECLARE p uuid := gen_random_uuid(); i uuid := gen_random_uuid();
BEGIN
 INSERT INTO pg_temp.projects VALUES (p, gen_random_uuid(), 'ACTIVE');
 INSERT INTO pg_temp.incidents VALUES (i,p,'OPEN',NULL,'PENDING',NULL,NULL);
 UPDATE pg_temp.incidents SET status='OPEN';
 UPDATE pg_temp.incidents SET investigation_status='IN_PROGRESS';
 UPDATE pg_temp.incidents SET investigation_status='FAILED',next_retry_at=now()+interval '1 minute';
 IF (SELECT count(*) FROM pg_temp.incident_email_outbox) <> 1 OR
    NOT EXISTS (SELECT 1 FROM pg_temp.incident_email_outbox WHERE event_type='DETECTED')
 THEN RAISE EXCEPTION 'Detection or retry test failed'; END IF;
 UPDATE pg_temp.incidents SET investigation_status='IN_PROGRESS',next_retry_at=NULL;
 UPDATE pg_temp.incidents SET investigation_status='COMPLETED',investigation_report='{}';
 UPDATE pg_temp.incidents SET investigation_status='COMPLETED';
 INSERT INTO pg_temp.incidents VALUES (gen_random_uuid(),p,'OPEN',NULL,'PENDING',NULL,NULL);
 UPDATE pg_temp.incidents SET investigation_status='FAILED' WHERE id<>i;
 IF (SELECT count(*) FROM pg_temp.incident_email_outbox) <> 4
 OR NOT EXISTS (SELECT 1 FROM pg_temp.incident_email_outbox WHERE incident_id=i AND event_type='COMPLETED')
 OR NOT EXISTS (SELECT 1 FROM pg_temp.incident_email_outbox WHERE incident_id<>i AND event_type='FAILED')
 THEN RAISE EXCEPTION 'Terminal status test failed'; END IF;
 RAISE NOTICE 'PASS: detection, retry suppression, completion and final failure';
END;
$$;
ROLLBACK;
