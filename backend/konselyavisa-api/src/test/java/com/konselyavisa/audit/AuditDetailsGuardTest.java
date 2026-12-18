package com.konselyavisa.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.konselyavisa.common.exception.BusinessException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditDetailsGuardTest {

    @Test
    void acceptsAllowlistedSafeKeys() {
        Map<String, Object> sanitized = AuditDetailsGuard.sanitize(Map.of(
                "caseId", "c1",
                "documentId", "d1",
                "requirementCode", "PASSPORT",
                "messageKey", "document.downloaded"));

        assertThat(sanitized)
                .containsEntry("requirementCode", "PASSPORT")
                .containsEntry("messageKey", "document.downloaded");
    }

    @Test
    void rejectsPassportNumberAndForbiddenIdentityKeys() {
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("passportNumber", "X123")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.audit.details_forbidden");
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("extractedFields", Map.of("givenName", "Ada"))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.audit.details_forbidden");
    }

    @Test
    void rejectsUnknownAndNestedKeys() {
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("email", "a@b.c")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.audit.details_forbidden");
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("meta", Map.of("passportNumber", "X123"))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.audit.details_forbidden");
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("items", List.of("x"))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.audit.details_forbidden");
    }
}
