package com.konselyavisa.payment;

import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.organization.FeatureFlagService;
import com.konselyavisa.payment.provider.PaymentProviderCodes;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Settings still choose which provider to use; {@code feature_flags} decide whether that
 * provider is offered. MOCK also requires {@code konselyavisa.payment.mock-allowed}. A
 * disabled provider fails checkout; it never falls back to MOCK.
 */
@Component
public class PaymentProviderAccessGuard {

    private final FeatureFlagService featureFlagService;
    private final PaymentProperties paymentProperties;

    public PaymentProviderAccessGuard(FeatureFlagService featureFlagService, PaymentProperties paymentProperties) {
        this.featureFlagService = featureFlagService;
        this.paymentProperties = paymentProperties;
    }

    public String resolveEnabledCode(String requestedCode) {
        if (requestedCode == null || requestedCode.isBlank()) {
            return requireMock();
        }
        String code = requestedCode.toUpperCase(Locale.ROOT);
        if (PaymentProviderCodes.MOCK.equals(code)) {
            return requireMock();
        }
        if (featureFlagService.isPaymentProviderEnabled(code)) {
            return code;
        }
        throw BusinessException.forbidden("error.payment.provider_disabled");
    }

    /**
     * True only when the runtime allows MOCK and the current tenant (org flag wins over
     * global) has {@code payment.provider.MOCK} enabled.
     */
    public boolean isMockPaymentEnabled() {
        return paymentProperties.isMockAllowed()
                && featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.MOCK);
    }

    /**
     * First MOCK webhook gate: runtime only. Organization is unknown until payment lookup;
     * the org flag is applied afterwards with the same rule as checkout.
     */
    public void assertMockRuntimeAllowed() {
        if (!paymentProperties.isMockAllowed()) {
            throw BusinessException.forbidden("error.payment.mock_disabled");
        }
    }

    public void assertMockEnabledForCurrentOrganization() {
        if (!isMockPaymentEnabled()) {
            throw BusinessException.forbidden("error.payment.mock_disabled");
        }
    }

    public void assertMockEnabledForOrganization(UUID organizationId) {
        if (!paymentProperties.isMockAllowed()
                || !featureFlagService.isPaymentProviderEnabledForOrganization(
                        PaymentProviderCodes.MOCK, organizationId)) {
            throw BusinessException.forbidden("error.payment.mock_disabled");
        }
    }

    private String requireMock() {
        if (!isMockPaymentEnabled()) {
            throw BusinessException.forbidden("error.payment.mock_disabled");
        }
        return PaymentProviderCodes.MOCK;
    }
}
