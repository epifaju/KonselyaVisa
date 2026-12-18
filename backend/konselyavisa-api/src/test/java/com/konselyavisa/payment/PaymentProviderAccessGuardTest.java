package com.konselyavisa.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.organization.FeatureFlagService;
import com.konselyavisa.payment.provider.PaymentProviderCodes;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class PaymentProviderAccessGuardTest {

    @Mock
    private FeatureFlagService featureFlagService;

    @Mock
    private PaymentProperties paymentProperties;

    @InjectMocks
    private PaymentProviderAccessGuard guard;

    @Test
    void mockIsReturnedWhenRuntimeAndFlagAllowIt() {
        when(paymentProperties.isMockAllowed()).thenReturn(true);
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.MOCK)).thenReturn(true);

        assertThat(guard.resolveEnabledCode(null)).isEqualTo(PaymentProviderCodes.MOCK);
        assertThat(guard.resolveEnabledCode("mock")).isEqualTo(PaymentProviderCodes.MOCK);
        assertThat(guard.isMockPaymentEnabled()).isTrue();
    }

    @Test
    void mockIsGatedWhenRuntimeDisallowsIt() {
        when(paymentProperties.isMockAllowed()).thenReturn(false);

        assertThatThrownBy(() -> guard.resolveEnabledCode("MOCK"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getMessageKey()).isEqualTo("error.payment.mock_disabled");
                    assertThat(business.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
        assertThat(guard.isMockPaymentEnabled()).isFalse();
    }

    @Test
    void mockIsGatedWhenFlagIsOff() {
        when(paymentProperties.isMockAllowed()).thenReturn(true);
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.MOCK)).thenReturn(false);

        assertThatThrownBy(() -> guard.resolveEnabledCode(null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.payment.mock_disabled");
    }

    @Test
    void disabledStripeThrowsAndDoesNotReturnMock() {
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.STRIPE)).thenReturn(false);

        assertThatThrownBy(() -> guard.resolveEnabledCode("STRIPE"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getMessageKey()).isEqualTo("error.payment.provider_disabled");
                    assertThat(business.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
    }

    @Test
    void enabledStripeIsKept() {
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.STRIPE)).thenReturn(true);
        assertThat(guard.resolveEnabledCode("stripe")).isEqualTo(PaymentProviderCodes.STRIPE);
    }

    @Test
    void enabledCinetPayIsKept() {
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.CINETPAY)).thenReturn(true);
        assertThat(guard.resolveEnabledCode("cinetpay")).isEqualTo(PaymentProviderCodes.CINETPAY);
    }

    @Test
    void enabledPayDunyaIsKept() {
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.PAYDUNYA)).thenReturn(true);
        assertThat(guard.resolveEnabledCode("paydunya")).isEqualTo(PaymentProviderCodes.PAYDUNYA);
    }

    @Test
    void enabledManualIsKept() {
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.MANUAL)).thenReturn(true);
        assertThat(guard.resolveEnabledCode("manual")).isEqualTo(PaymentProviderCodes.MANUAL);
    }

    @Test
    void mockWebhookRuntimeGateFailsClosedWhenMockIsOff() {
        when(paymentProperties.isMockAllowed()).thenReturn(false);

        assertThatThrownBy(() -> guard.assertMockRuntimeAllowed())
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.payment.mock_disabled");
    }

    @Test
    void mockTargetOrgGateUsesTheNamedOrganization() {
        UUID target = UUID.randomUUID();
        when(paymentProperties.isMockAllowed()).thenReturn(true);
        when(featureFlagService.isPaymentProviderEnabledForOrganization(PaymentProviderCodes.MOCK, target))
                .thenReturn(false);

        assertThatThrownBy(() -> guard.assertMockEnabledForOrganization(target))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.payment.mock_disabled");
    }

    @Test
    void mockWebhookOrgGateUsesTheSameRuleAsCheckout() {
        when(paymentProperties.isMockAllowed()).thenReturn(true);
        when(featureFlagService.isPaymentProviderEnabled(PaymentProviderCodes.MOCK)).thenReturn(false);

        assertThatThrownBy(() -> guard.assertMockEnabledForCurrentOrganization())
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.payment.mock_disabled");
    }
}
