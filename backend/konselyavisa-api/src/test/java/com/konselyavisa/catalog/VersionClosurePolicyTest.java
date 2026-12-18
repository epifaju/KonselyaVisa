package com.konselyavisa.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.konselyavisa.catalog.domain.ProcedureVersion;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VersionClosurePolicyTest {

    @Test
    void paymentRequiredOnlyWhenAmountMinorIsPositive() {
        ProcedureVersion version = new ProcedureVersion();
        version.setPricing(Map.of("currency", "EUR", "amountMinor", 8500));
        assertThat(VersionClosurePolicy.paymentRequired(version)).isTrue();

        version.setPricing(Map.of("currency", "EUR", "amountMinor", 0));
        assertThat(VersionClosurePolicy.paymentRequired(version)).isFalse();

        version.setPricing(Map.of());
        assertThat(VersionClosurePolicy.paymentRequired(version)).isFalse();
    }

    @Test
    void appointmentRequiredDefaultsToTrueWhenFlagMissingOnNewVersion() {
        ProcedureVersion version = new ProcedureVersion();
        assertThat(VersionClosurePolicy.appointmentRequired(version)).isTrue();
        assertThat(VersionClosurePolicy.appointmentRequired(null)).isTrue();

        version.setAppointmentRequired(false);
        assertThat(VersionClosurePolicy.appointmentRequired(version)).isFalse();
    }
}
