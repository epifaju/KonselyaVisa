package com.konselyavisa.privacy.persistence;

import com.konselyavisa.document.domain.CaseDocument;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class DocumentRetentionClaimer {

    @PersistenceContext
    private EntityManager entityManager;

    @SuppressWarnings("unchecked")
    public List<CaseDocument> lockDue(Instant now, int batchSize) {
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
}
