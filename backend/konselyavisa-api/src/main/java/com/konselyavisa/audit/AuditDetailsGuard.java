package com.konselyavisa.audit;

import com.konselyavisa.common.exception.BusinessException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Audit details keep a closed set of non-identity keys. Unknown or nested values are rejected.
 */
public final class AuditDetailsGuard {

    static final Set<String> ALLOWED_KEYS = Set.of(
            "caseId",
            "documentId",
            "requirementCode",
            "messageKey",
            "reference",
            "decision",
            "paymentId",
            "orderId",
            "providerCode");

    private AuditDetailsGuard() {}

    public static Map<String, Object> sanitize(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        details.forEach((key, value) -> {
            if (key == null || !ALLOWED_KEYS.contains(key)) {
                throw BusinessException.badRequest("error.audit.details_forbidden");
            }
            if (value != null && !(value instanceof String) && !(value instanceof Number) && !(value instanceof Boolean)) {
                throw BusinessException.badRequest("error.audit.details_forbidden");
            }
            copy.put(key, value);
        });
        return copy;
    }
}
