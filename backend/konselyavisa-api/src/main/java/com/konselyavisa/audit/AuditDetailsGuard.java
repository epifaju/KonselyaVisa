package com.konselyavisa.audit;

import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.dossier.ApplicantFactsGuard;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AuditDetailsGuard {

    private AuditDetailsGuard() {}

    public static Map<String, Object> sanitize(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return Map.of();
        }
        return sanitizeMap(details);
    }

    private static Map<String, Object> sanitizeMap(Map<String, Object> details) {
        ApplicantFactsGuard.sanitize(details);
        Map<String, Object> copy = new LinkedHashMap<>();
        details.forEach((key, value) -> copy.put(key, sanitizeValue(value)));
        for (String key : copy.keySet()) {
            String normalized = key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
            if (normalized.contains("passportnumber") || normalized.contains("extractedfields")) {
                throw BusinessException.badRequest("error.case.sensitive_fact_forbidden");
            }
        }
        return copy;
    }

    private static Object sanitizeValue(Object value) {
        if (value instanceof Map<?, ?> nested) {
            Map<String, Object> nestedMap = new LinkedHashMap<>();
            nested.forEach((key, nestedValue) -> {
                if (key instanceof String text) {
                    nestedMap.put(text, nestedValue);
                }
            });
            return sanitizeMap(nestedMap);
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>();
            for (Object item : list) {
                copy.add(sanitizeValue(item));
            }
            return copy;
        }
        return value;
    }
}
