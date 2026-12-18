package com.konselyavisa.privacy;

import com.konselyavisa.catalog.domain.ProcedureVersion;
import com.konselyavisa.privacy.domain.OrganizationDpaAgreement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Retention for a document code comes from the frozen procedure version.
 * The active DPA duration is the legal floor when it is longer.
 */
@Component
public class DocumentRetentionPolicy {

    public Instant retentionUntil(
            ProcedureVersion frozenVersion,
            String requirementCode,
            Instant uploadedAt,
            OrganizationDpaAgreement dpa) {
        int codeDays = retentionDaysForCode(frozenVersion, requirementCode);
        int dpaDays = dpa == null ? OrganizationDpaCatalog.DEFAULT_RETENTION_DAYS : dpa.getRetentionDays();
        int days = Math.max(codeDays, dpaDays);
        Instant start = uploadedAt == null ? Instant.now() : uploadedAt;
        return start.plus(days, ChronoUnit.DAYS);
    }

    public int retentionDaysForCode(ProcedureVersion frozenVersion, String requirementCode) {
        if (frozenVersion == null || frozenVersion.getDocumentRequirements() == null || requirementCode == null) {
            return 0;
        }
        List<Map<String, Object>> requirements = frozenVersion.getDocumentRequirements();
        for (Map<String, Object> requirement : requirements) {
            Object code = requirement.get("code");
            if (code != null && requirementCode.equalsIgnoreCase(code.toString())) {
                return asDays(requirement.get("retentionDays"));
            }
        }
        return 0;
    }

    private static int asDays(Object value) {
        if (value instanceof Number number) {
            return Math.max(0, number.intValue());
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Math.max(0, Integer.parseInt(text.trim()));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }
}
