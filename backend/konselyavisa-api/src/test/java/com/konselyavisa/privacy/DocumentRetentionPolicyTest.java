package com.konselyavisa.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import com.konselyavisa.catalog.domain.ProcedureVersion;
import com.konselyavisa.privacy.domain.OrganizationDpaAgreement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DocumentRetentionPolicyTest {

    private final DocumentRetentionPolicy policy = new DocumentRetentionPolicy();

    @Test
    void twoCodesYieldTwoDeadlinesWhenDpaIsShorter() {
        ProcedureVersion version = versionWith(365, 90);
        Instant uploadedAt = Instant.parse("2026-01-01T00:00:00Z");
        OrganizationDpaAgreement dpa = dpa(1);

        Instant passport = policy.retentionUntil(version, "PASSPORT", uploadedAt, dpa);
        Instant photo = policy.retentionUntil(version, "PHOTO", uploadedAt, dpa);

        assertThat(passport).isEqualTo(uploadedAt.plus(365, ChronoUnit.DAYS));
        assertThat(photo).isEqualTo(uploadedAt.plus(90, ChronoUnit.DAYS));
        assertThat(passport).isNotEqualTo(photo);
    }

    @Test
    void requirementCodesMatchCaseInsensitively() {
        ProcedureVersion version = versionWith(365, 90);
        Instant uploadedAt = Instant.parse("2026-01-01T00:00:00Z");
        OrganizationDpaAgreement dpa = dpa(1);

        assertThat(policy.retentionUntil(version, "passport", uploadedAt, dpa))
                .isEqualTo(uploadedAt.plus(365, ChronoUnit.DAYS));
        assertThat(policy.retentionUntil(version, "Photo", uploadedAt, dpa))
                .isEqualTo(uploadedAt.plus(90, ChronoUnit.DAYS));
    }

    @Test
    void dpaDurationIsTheFloorWhenLongerThanTheDocumentCode() {
        ProcedureVersion version = versionWith(365, 90);
        Instant uploadedAt = Instant.parse("2026-01-01T00:00:00Z");
        OrganizationDpaAgreement dpa = dpa(1825);

        assertThat(policy.retentionUntil(version, "PHOTO", uploadedAt, dpa))
                .isEqualTo(uploadedAt.plus(1825, ChronoUnit.DAYS));
    }

    private static ProcedureVersion versionWith(int passportDays, int photoDays) {
        ProcedureVersion version = new ProcedureVersion();
        version.setDocumentRequirements(List.of(
                Map.of("code", "PASSPORT", "retentionDays", passportDays),
                Map.of("code", "PHOTO", "retentionDays", photoDays)));
        return version;
    }

    private static OrganizationDpaAgreement dpa(int days) {
        OrganizationDpaAgreement agreement = new OrganizationDpaAgreement();
        agreement.setRetentionDays(days);
        return agreement;
    }
}
