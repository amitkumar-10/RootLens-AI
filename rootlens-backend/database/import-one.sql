-- Optional. Run only for the named local test incident, never a bulk import.
BEGIN;
WITH target AS (
 SELECT id,investigation_completed_at,investigation_report FROM incidents
 WHERE id='839f453b-529e-433e-8d10-d2b17b93bc95'
 AND project_id='27ce81dc-8729-4a75-8cd5-28082662e83e'
 AND status IN ('OPEN','ACKNOWLEDGED') AND recovered_at IS NULL
 AND investigation_status='COMPLETED' FOR UPDATE
)
SELECT rootlens_add_reviews(id,investigation_completed_at,investigation_report) AS added FROM target;
COMMIT;
