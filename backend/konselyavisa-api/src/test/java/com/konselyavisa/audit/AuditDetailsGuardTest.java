package com.konselyavisa.audit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.konselyavisa.common.exception.BusinessException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditDetailsGuardTest {

    @Test
    void rejectsPassportNumberAndForbiddenIdentityKeys() {
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("passportNumber", "X123")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.sensitive_fact_forbidden");
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("extractedFields", Map.of("givenName", "Ada"))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.sensitive_fact_forbidden");
    }

    @Test
    void rejectsNestedPassportNumber() {
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("meta", Map.of("passportNumber", "X123"))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.sensitive_fact_forbidden");
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("items", List.of(Map.of("extractedFields", Map.of())))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.sensitive_fact_forbidden");
        assertThatThrownBy(() -> AuditDetailsGuard.sanitize(Map.of("Extracted_Fields", Map.of("givenName", "Ada"))))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.sensitive_fact_forbidden");
    }
}
