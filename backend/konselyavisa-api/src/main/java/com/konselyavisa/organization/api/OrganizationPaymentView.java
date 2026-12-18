package com.konselyavisa.organization.api;

import com.konselyavisa.payment.PaymentProviderAccessGuard;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Adds runtime payment capabilities to organization reads without persisting them in JSONB.
 */
@Component
public class OrganizationPaymentView {

    private final PaymentProviderAccessGuard paymentProviderAccessGuard;

    public OrganizationPaymentView(PaymentProviderAccessGuard paymentProviderAccessGuard) {
        this.paymentProviderAccessGuard = paymentProviderAccessGuard;
    }

    public OrganizationResponse withRuntimeFlags(OrganizationResponse response) {
        Map<String, Object> settings = new HashMap<>();
        if (response.settings() != null) {
            settings.putAll(response.settings());
        }
        settings.put("mockPaymentEnabled", paymentProviderAccessGuard.isMockPaymentEnabled());
        return new OrganizationResponse(
                response.id(),
                response.code(),
                response.slug(),
                response.nameI18n(),
                response.status(),
                response.defaultLocale(),
                response.defaultCurrency(),
                settings);
    }
}
