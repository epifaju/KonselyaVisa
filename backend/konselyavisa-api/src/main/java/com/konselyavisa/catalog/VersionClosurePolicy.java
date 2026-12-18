package com.konselyavisa.catalog;

import com.konselyavisa.catalog.domain.ProcedureVersion;
import java.util.Map;

/**
 * Reads closure prerequisites from the frozen procedure version. Java does not
 * name a procedure code: payment follows {@code pricing.amountMinor}, appointment
 * follows {@code appointmentRequired} (missing flag defaults to required).
 */
public final class VersionClosurePolicy {

    private VersionClosurePolicy() {}

    public static boolean paymentRequired(ProcedureVersion version) {
        if (version == null) {
            return false;
        }
        return amountMinor(version.getPricing()) > 0;
    }

    public static boolean appointmentRequired(ProcedureVersion version) {
        return version == null || version.isAppointmentRequired();
    }

    static long amountMinor(Map<String, Object> pricing) {
        if (pricing == null || pricing.isEmpty()) {
            return 0L;
        }
        Object raw = pricing.get("amountMinor");
        if (raw instanceof Number amount) {
            return amount.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }
}
