BEGIN;
CREATE TABLE IF NOT EXISTS incident_action_reviews (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    incident_id uuid NOT NULL REFERENCES incidents(id) ON DELETE CASCADE,
    report_completed_at timestamptz NOT NULL,
    category text NOT NULL CHECK (category IN ('IMMEDIATE','PREVENTIVE')),
    position_no integer NOT NULL CHECK (position_no >= 1),
    recommendation jsonb NOT NULL CHECK (jsonb_typeof(recommendation) = 'object'),
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','APPROVED','REJECTED','SUPERSEDED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    decided_at timestamptz,
    decided_by uuid,
    reason text,
    UNIQUE (incident_id, report_completed_at, category, position_no),
    CHECK ((state IN ('PENDING','SUPERSEDED') AND decided_at IS NULL AND decided_by IS NULL AND reason IS NULL)
        OR (state IN ('APPROVED','REJECTED') AND decided_at IS NOT NULL AND decided_by IS NOT NULL
            AND reason IS NOT NULL AND length(btrim(reason)) BETWEEN 1 AND 500))
);

CREATE OR REPLACE FUNCTION rootlens_add_reviews(incident_key uuid, completed timestamptz, report_text text)
RETURNS integer LANGUAGE plpgsql AS $$
DECLARE doc jsonb; added integer;
BEGIN
    IF completed IS NULL OR report_text IS NULL THEN RETURN 0; END IF;
    BEGIN
        doc := report_text::jsonb;
    EXCEPTION WHEN data_exception THEN
        RAISE WARNING 'Cannot read recommendations for incident %',incident_key;
        RETURN 0;
    END;
    INSERT INTO incident_action_reviews(incident_id,report_completed_at,category,position_no,recommendation)
    SELECT incident_key, completed, k.category, a.n::integer, a.item
    FROM (VALUES ('IMMEDIATE',doc->'immediateActions'),('PREVENTIVE',doc->'preventiveActions')) AS k(category,items)
    CROSS JOIN LATERAL jsonb_array_elements(
        CASE WHEN jsonb_typeof(k.items)='array' THEN k.items ELSE '[]'::jsonb END
    ) WITH ORDINALITY AS a(item,n)
    WHERE jsonb_typeof(a.item)='object' AND jsonb_typeof(a.item->'title')='string'
      AND btrim(a.item->>'title') <> '' AND jsonb_typeof(a.item->'description')='string'
      AND btrim(a.item->>'description') <> ''
    ON CONFLICT (incident_id,report_completed_at,category,position_no) DO NOTHING;
    GET DIAGNOSTICS added = ROW_COUNT;
    RETURN added;
END;
$$;

CREATE OR REPLACE FUNCTION rootlens_review_event() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE eligible boolean;
BEGIN
    eligible := NEW.status IN ('OPEN','ACKNOWLEDGED') AND NEW.recovered_at IS NULL
        AND NEW.investigation_status='COMPLETED' AND NEW.investigation_report IS NOT NULL
        AND NEW.investigation_completed_at IS NOT NULL;
    IF TG_OP='UPDATE' THEN
        IF NOT eligible OR NEW.investigation_completed_at IS DISTINCT FROM OLD.investigation_completed_at
            OR NEW.investigation_report IS DISTINCT FROM OLD.investigation_report THEN
            UPDATE incident_action_reviews SET state='SUPERSEDED'
            WHERE incident_id=NEW.id AND state='PENDING';
        ELSE
            RETURN NEW;
        END IF;
    END IF;
    IF eligible THEN
        PERFORM rootlens_add_reviews(NEW.id,NEW.investigation_completed_at,NEW.investigation_report);
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS rootlens_action_review ON incidents;
CREATE TRIGGER rootlens_action_review AFTER INSERT OR UPDATE OF status,recovered_at,
    investigation_status,investigation_completed_at,investigation_report ON incidents
    FOR EACH ROW EXECUTE FUNCTION rootlens_review_event();
COMMIT;
