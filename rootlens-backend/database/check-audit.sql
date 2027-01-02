BEGIN;
SET LOCAL search_path=pg_temp,public;
CREATE TEMP TABLE incidents(id uuid,project_id uuid);
CREATE TEMP TABLE incident_action_reviews (LIKE public.incident_action_reviews INCLUDING ALL);
CREATE TEMP TABLE approval_audit_events (LIKE public.approval_audit_events INCLUDING ALL);
CREATE TRIGGER test_review_history AFTER INSERT OR UPDATE OF state ON pg_temp.incident_action_reviews
 FOR EACH ROW EXECUTE FUNCTION public.rootlens_record_approval();
DO $$
DECLARE iid uuid:=gen_random_uuid(); pid uuid:=gen_random_uuid(); uid uuid:=gen_random_uuid();
BEGIN
 INSERT INTO pg_temp.incidents VALUES (iid,pid);
 INSERT INTO pg_temp.incident_action_reviews(incident_id,report_completed_at,category,position_no,recommendation)
 SELECT iid,now(),'IMMEDIATE',n,'{"title":"Test only"}'::jsonb FROM generate_series(1,3) AS s(n);
 UPDATE pg_temp.incident_action_reviews SET state='REJECTED',decided_by=uid,decided_at=now(),reason='Test rejection' WHERE position_no=1;
 UPDATE pg_temp.incident_action_reviews SET state='APPROVED',decided_by=uid,decided_at=now(),reason='Test approval' WHERE position_no=2;
 UPDATE pg_temp.incident_action_reviews SET state='SUPERSEDED' WHERE position_no=3;
 UPDATE pg_temp.incident_action_reviews SET state=state;
 IF (SELECT count(*) FROM pg_temp.approval_audit_events)<>6 OR
    (SELECT count(*) FROM pg_temp.approval_audit_events WHERE event_type='CREATED' AND actor_id IS NULL)<>3 OR
    NOT EXISTS (SELECT FROM pg_temp.approval_audit_events WHERE event_type='REJECTED' AND actor_id=uid AND reason='Test rejection' AND project_id=pid) OR
    NOT EXISTS (SELECT FROM pg_temp.approval_audit_events WHERE event_type='APPROVED' AND actor_id=uid) OR
    NOT EXISTS (SELECT FROM pg_temp.approval_audit_events WHERE event_type='SUPERSEDED' AND actor_id IS NULL)
 THEN RAISE EXCEPTION 'Audit test failed'; END IF;
 RAISE NOTICE 'PASS: creation, rejection, approval, supersession and unchanged state';
END;
$$;
ROLLBACK;
