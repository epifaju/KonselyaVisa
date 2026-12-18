package com.konselyavisa.organization;

import java.util.Map;
import java.util.Set;

/**
 * Runtime-only organization settings are returned on reads and must never be persisted in JSONB.
 */
public final class OrganizationSettingsRuntime {

    public static final String MOCK_PAYMENT_ENABLED = "mockPaymentEnabled";

    private static final Set<String> RUNTIME_ONLY_KEYS = Set.of(MOCK_PAYMENT_ENABLED);

    private OrganizationSettingsRuntime() {}

    public static void stripRuntimeOnly(Map<String, Object> settings) {
        if (settings == null || settings.isEmpty()) {
            return;
        }
        RUNTIME_ONLY_KEYS.forEach(settings::remove);
    }
}
