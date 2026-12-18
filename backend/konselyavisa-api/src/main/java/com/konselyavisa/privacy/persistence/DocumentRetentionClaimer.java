package com.konselyavisa.privacy.persistence;

import com.konselyavisa.document.domain.CaseDocument;
import com.konselyavisa.tenancy.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * Claims due documents across tenants for the retention scheduler.
 *
 * <p>The native query has no {@code organization_id} predicate. PostgreSQL RLS still applies:
 * rows are visible only when {@code app.is_platform_admin} is true. This class refuses to run
 * unless {@link TenantContext} already carries that explicit elevation. It does not set the
 * elevation itself and does not bypass RLS.
 */
@Repository
public class DocumentRetentionClaimer {

    @PersistenceContext
    private EntityManager entityManager;

    @SuppressWarnings("unchecked")
    public List<CaseDocument> lockDue(Instant now, int batchSize) {
        if (!TenantContext.isPlatformAdmin()) {
            throw new IllegalStateException(
                    "Document retention claim requires explicit platform-admin elevation");
        }
        return entityManager
                .createNativeQuery(
                        """
                        SELECT *
                        FROM documents
                        WHERE content_purged = FALSE
                          AND retention_until IS NOT NULL
                          AND retention_until <= :now
                        ORDER BY retention_until ASC
                        LIMIT :batch
                        FOR UPDATE SKIP LOCKED
                        """,
                        CaseDocument.class)
                .setParameter("now", Timestamp.from(now))
                .setParameter("batch", batchSize)
                .getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<CaseDocument> lockPurgedWithStorageKey(int batchSize) {
        if (!TenantContext.isPlatformAdmin()) {
            throw new IllegalStateException(
                    "Document retention claim requires explicit platform-admin elevation");
        }
        return entityManager
                .createNativeQuery(
                        """
                        SELECT *
                        FROM documents
                        WHERE content_purged = TRUE
                          AND storage_key IS NOT NULL
                        ORDER BY updated_at ASC
                        LIMIT :batch
                        FOR UPDATE SKIP LOCKED
                        """,
                        CaseDocument.class)
                .setParameter("batch", batchSize)
                .getResultList();
    }
}
