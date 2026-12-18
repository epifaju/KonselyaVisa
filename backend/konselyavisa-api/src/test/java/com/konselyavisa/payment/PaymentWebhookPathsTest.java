package com.konselyavisa.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookPathsTest {

    @Mock
    private HttpServletRequest request;

    @Test
    void encodedMockProviderIsCanonicalized() {
        assertThat(PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/M%4FCK"))
                .isEqualTo("/api/v1/payments/webhooks/MOCK");
        assertThat(PaymentWebhookPaths.isMockWebhook("/api/v1/payments/webhooks/MOCK")).isTrue();
        assertThat(PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/%4d%4f%43%4b"))
                .isEqualTo("/api/v1/payments/webhooks/MOCK");
        assertThat(PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/M%254FCK"))
                .isEqualTo("/api/v1/payments/webhooks/MOCK");
    }

    @Test
    void matrixParamsAndDotSegmentsCannotHideMock() {
        assertThat(PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/MOCK;jsessionid=x"))
                .isEqualTo("/api/v1/payments/webhooks/MOCK");
        assertThat(PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/STRIPE/../MOCK"))
                .isEqualTo("/api/v1/payments/webhooks/MOCK");
        assertThat(PaymentWebhookPaths.isMockWebhook(
                        PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/STRIPE/../M%4FCK")))
                .isTrue();
    }

    @Test
    void stripeWebhookIsNotTreatedAsMock() {
        assertThat(PaymentWebhookPaths.isMockWebhook(
                        PaymentWebhookPaths.canonicalize("/api/v1/payments/webhooks/STRIPE")))
                .isFalse();
    }

    @Test
    void requestUsesServletPathWhenPresent() {
        when(request.getServletPath()).thenReturn("/api/v1/payments/webhooks/M%4FCK");
        when(request.getPathInfo()).thenReturn(null);

        assertThat(PaymentWebhookPaths.isMockWebhook(request)).isTrue();
    }
}
