-- Follow-up to V33: case-insensitive requirement matching, and purged documents
-- keep audit metadata without recoverable filename, hash, or validations.
-- storage_key stays until the Java leftover-object cleanup deletes MinIO bytes.
-- Existing RLS policies on documents remain in force.

ALTER TABLE documents
    ALTER COLUMN storage_key DROP NOT NULL;

ALTER TABLE documents DROP CONSTRAINT chk_documents_sha256;
ALTER TABLE documents DROP CONSTRAINT chk_documents_size;

UPDATE documents
SET original_filename = 'purged',
    sha256 = '',
    size_bytes = 0,
    duplicate_hash = FALSE,
    extracted_fields_cipher = NULL,
    document_validations = '{}'::jsonb,
    ai_confidence = NULL,
    extraction_source = NULL
WHERE content_purged = TRUE;

ALTER TABLE documents
    ADD CONSTRAINT chk_documents_sha256 CHECK (
        (content_purged = TRUE AND sha256 = '')
        OR sha256 ~ '^[0-9a-f]{64}$'
    );

ALTER TABLE documents
    ADD CONSTRAINT chk_documents_size CHECK (
        (content_purged = TRUE AND size_bytes >= 0)
        OR size_bytes > 0
    );

UPDATE procedure_versions
SET document_requirements = (
    SELECT COALESCE(jsonb_agg(
        CASE
            WHEN upper(elem->>'code') = 'PASSPORT'
                 AND (elem->>'retentionDays') IS NULL
                THEN elem || '{"retentionDays": 365}'::jsonb
            WHEN upper(elem->>'code') = 'PHOTO'
                 AND (elem->>'retentionDays') IS NULL
                THEN elem || '{"retentionDays": 90}'::jsonb
            ELSE elem
        END
        ORDER BY ordinality
    ), '[]'::jsonb)
    FROM jsonb_array_elements(document_requirements) WITH ORDINALITY AS t(elem, ordinality)
)
WHERE id = 'b1111111-1111-1111-1111-111111111112';

-- Recompute with case-insensitive codes, but never shorten an existing deadline.
UPDATE documents d
SET retention_until = GREATEST(
    COALESCE(d.retention_until, d.created_at),
    d.created_at + make_interval(days => GREATEST(
        COALESCE((
            SELECT CASE
                WHEN req->>'retentionDays' ~ '^[0-9]+$' THEN (req->>'retentionDays')::int
                ELSE 0
            END
            FROM cases c
            JOIN procedure_versions pv ON pv.id = c.procedure_version_id
            CROSS JOIN LATERAL jsonb_array_elements(pv.document_requirements) req
            WHERE c.id = d.case_id
              AND lower(req->>'code') = lower(d.requirement_code)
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
)
WHERE d.content_purged = FALSE;
