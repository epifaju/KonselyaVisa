package com.konselyavisa.catalog.service;

import com.konselyavisa.common.exception.BusinessException;
import java.util.Map;

public final class EligibilityRulesPublishGuard {

    private EligibilityRulesPublishGuard() {}

    public static void requireRules(Map<String, Object> rules) {
        if (rules == null || rules.isEmpty()) {
            throw BusinessException.badRequest("error.catalog.eligibility_rules_required");
        }
    }
}
