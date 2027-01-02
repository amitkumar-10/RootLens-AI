-- Use a fresh connection. Only temporary tables are modified.
BEGIN;
SET LOCAL search_path=pg_temp,public;
CREATE TEMP TABLE incident_action_reviews (LIKE public.incident_action_reviews INCLUDING ALL);
CREATE TEMP TABLE incidents (id uuid, status text, recovered_at timestamptz,
 investigation_status text, investigation_completed_at timestamptz, investigation_report text);
CREATE TRIGGER check_action AFTER INSERT OR UPDATE ON pg_temp.incidents
 FOR EACH ROW EXECUTE FUNCTION public.rootlens_review_event();
DO $$
DECLARE key_id uuid:=gen_random_uuid(); finished timestamptz:=now();
    doc text:='{"immediateActions":[{"title":"Check","description":"Read metrics"}],"preventiveActions":[{"title":"Monitor","description":"Review alerts"}]}';
BEGIN
 INSERT INTO pg_temp.incidents VALUES(key_id,'OPEN',NULL,'IN_PROGRESS',NULL,NULL);
 UPDATE pg_temp.incidents SET investigation_status='COMPLETED',investigation_completed_at=finished,investigation_report=doc;
 PERFORM public.rootlens_add_reviews(key_id,finished,doc);
 IF (SELECT count(*) FROM pg_temp.incident_action_reviews WHERE state='PENDING')<>2 THEN
    RAISE EXCEPTION 'Creation or deduplication failed'; END IF;
 UPDATE pg_temp.incident_action_reviews SET state='APPROVED',decided_at=now(),decided_by=gen_random_uuid(),reason='Reviewed'
 WHERE category='IMMEDIATE' AND state='PENDING';
 UPDATE pg_temp.incidents SET status='RESOLVED';
 IF (SELECT count(*) FROM pg_temp.incident_action_reviews WHERE state='SUPERSEDED')<>1 OR
    (SELECT count(*) FROM pg_temp.incident_action_reviews WHERE state='APPROVED')<>1 THEN
    RAISE EXCEPTION 'History or supersession failed'; END IF;
 RAISE NOTICE 'PASS: creation, deduplication, history and supersession';
END;
$$;
ROLLBACK;
