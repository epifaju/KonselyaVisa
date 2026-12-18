package com.konselyavisa.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.konselyavisa.catalog.CatalogIds;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.dossier.CaseFile;
import com.konselyavisa.dossier.CaseFileRepository;
import com.konselyavisa.dossier.CaseService;
import com.konselyavisa.dossier.api.ApplicantRequest;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.dossier.api.CreateCaseRequest;
import com.konselyavisa.organization.DemoOrganization;
import com.konselyavisa.outbox.domain.OutboxEventTypes;
import com.konselyavisa.outbox.persistence.OutboxEventRepository;
import com.konselyavisa.payment.domain.CaseOrder;
import com.konselyavisa.payment.domain.OrderStatus;
import com.konselyavisa.payment.domain.Payment;
import com.konselyavisa.payment.domain.PaymentStatus;
import com.konselyavisa.payment.persistence.CaseOrderRepository;
import com.konselyavisa.payment.persistence.PaymentRepository;
import com.konselyavisa.payment.persistence.PaymentWebhookReceiptRepository;
import com.konselyavisa.payment.provider.PaymentProviderCodes;
import com.konselyavisa.tenancy.TenantContext;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
@TestPropertySource(properties = "konselyavisa.payment.mock-allowed=false")
class MockPaymentDisabledIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("konselyavisa")
            .withUsername("konselyavisa")
            .withPassword("konselyavisa");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "konselyavisa_app");
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:1/realms/konselyavisa/protocol/openid-connect/certs");
        registry.add("management.otlp.tracing.export.enabled", () -> "false");
        registry.add("management.tracing.enabled", () -> "false");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private CaseService caseService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private CaseFileRepository caseFileRepository;

    @Autowired
    private CaseOrderRepository caseOrderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private PaymentWebhookReceiptRepository webhookReceiptRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void mockWebhookIsForbiddenAndLeavesSeededOrderUnpaid() throws Exception {
        TenantContext.setOrganizationId(DemoOrganization.ID);
        CaseResponse created = caseService.create(new CreateCaseRequest(
                CatalogIds.VISA_TOURISM_FR_GW,
                new ApplicantRequest(
                        "mock-off@example.com", "Awa", Map.of("nationality", "PT", "passportValidityMonths", 12))));

        assertThatThrownBy(() -> paymentService.createCheckout(created.id()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.payment.mock_disabled");

        String providerReference = "mock_seeded_" + created.id();
        UUID paymentId = seedPendingMockPayment(created.id(), providerReference);

        String webhook =
                """
                {"providerReference":"%s","idempotencyKey":"evt-mock-off","event":"payment.completed"}
                """
                        .formatted(providerReference);

        mockMvc.perform(post("/api/v1/payments/webhooks/MOCK")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhook))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/payments/webhooks/MOCK")
                        .with(jwt().jwt(token -> token.claim("organization_id", DemoOrganization.ID.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_CITIZEN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhook))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.messageKey").value("error.payment.mock_disabled"));

        TenantContext.setOrganizationId(DemoOrganization.ID);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Payment payment = paymentRepository.findDetailedById(paymentId).orElseThrow();
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(payment.getOrder().getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
            assertThat(webhookReceiptRepository.existsByProviderCodeAndIdempotencyKey(
                            PaymentProviderCodes.MOCK, "evt-mock-off"))
                    .isFalse();
            assertThat(outboxEventRepository.findByAggregateIdAndEventTypeOrderByCreatedAtAsc(
                            created.id(), OutboxEventTypes.PAYMENT_COMPLETED))
                    .isEmpty();
        });
    }

    private UUID seedPendingMockPayment(UUID caseId, String providerReference) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            CaseFile caseFile = caseFileRepository.findDetailedById(caseId).orElseThrow();
            CaseOrder order = new CaseOrder();
            order.setCaseFile(caseFile);
            order.setReference("ORD-MOCK-OFF");
            order.setCurrency("EUR");
            order.setAmountMinor(8500L);
            order.setStatus(OrderStatus.PENDING_PAYMENT);
            order.setProviderCode(PaymentProviderCodes.MOCK);
            caseOrderRepository.saveAndFlush(order);

            Payment payment = new Payment();
            payment.setOrder(order);
            payment.setProviderCode(PaymentProviderCodes.MOCK);
            payment.setProviderReference(providerReference);
            payment.setStatus(PaymentStatus.PENDING);
            payment.setCurrency("EUR");
            payment.setAmountMinor(8500L);
            paymentRepository.saveAndFlush(payment);
            return payment.getId();
        });
    }
}
