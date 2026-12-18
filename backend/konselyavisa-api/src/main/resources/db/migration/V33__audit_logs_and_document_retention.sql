-- Compliance: tenant audit trail + per-document-code retention on frozen procedure versions.

CREATE TABLE audit_logs (
    id                  UUID PRIMARY KEY,
    organization_id     UUID         NOT NULL REFERENCES organizations (id),
    actor_subject       VARCHAR(100),
    action              VARCHAR(40)  NOT NULL,
    resource_type       VARCHAR(40)  NOT NULL,
    resource_id         UUID,
    details_json        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    CONSTRAINT chk_audit_logs_action CHECK (action IN (
        'CASE_VIEWED', 'DOCUMENT_DOWNLOADED', 'DOCUMENT_REVIEWED', 'PAYMENT_CONFIRMED'
    )),
    CONSTRAINT chk_audit_logs_details CHECK (jsonb_typeof(details_json) = 'object')
);

CREATE INDEX idx_audit_logs_org_created ON audit_logs (organization_id, created_at DESC);
CREATE INDEX idx_audit_logs_resource ON audit_logs (resource_type, resource_id);

ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_logs FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON audit_logs
    USING (app_is_platform_admin() OR organization_id = app_current_org())
    WITH CHECK (app_is_platform_admin() OR organization_id = app_current_org());

GRANT SELECT, INSERT ON audit_logs TO konselyavisa_app;
REVOKE UPDATE, DELETE, TRUNCATE ON audit_logs FROM konselyavisa_app;

ALTER TABLE documents
    ADD COLUMN retention_until TIMESTAMPTZ,
    ADD COLUMN content_purged BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_documents_retention_due
    ON documents (retention_until)
    WHERE content_purged = FALSE;

UPDATE procedure_versions
SET document_requirements = (
    SELECT COALESCE(jsonb_agg(
        CASE
            WHEN elem->>'code' = 'PASSPORT' THEN elem || '{"retentionDays": 365}'::jsonb
            WHEN elem->>'code' = 'PHOTO' THEN elem || '{"retentionDays": 90}'::jsonb
            ELSE elem
        END
        ORDER BY ordinality
    ), '[]'::jsonb)
    FROM jsonb_array_elements(document_requirements) WITH ORDINALITY AS t(elem, ordinality)
)
WHERE id = 'b1111111-1111-1111-1111-111111111112';

-- Historical rows uploaded before this migration must receive a deadline.
-- Code days come from the frozen procedure version; the active DPA is the floor.
UPDATE documents d
SET retention_until = d.created_at + make_interval(days => GREATEST(
    COALESCE((
        SELECT CASE
            WHEN req->>'retentionDays' ~ '^[0-9]+$' THEN (req->>'retentionDays')::int
            ELSE 0
        END
        FROM cases c
        JOIN procedure_versions pv ON pv.id = c.procedure_version_id
        CROSS JOIN LATERAL jsonb_array_elements(pv.document_requirements) req
        WHERE c.id = d.case_id
          AND req->>'code' = d.requirement_code
        LIMIT 1
    ), 0),
    COALESCE((
        SELECT a.retention_days
        FROM organization_dpa_agreements a
        WHERE a.organization_id = d.organization_id
          AND a.status = 'ACTIVE'
        LIMIT 1
    ), 1825)
)::int)
WHERE d.retention_until IS NULL;

