package com.konselyavisa.dossier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.konselyavisa.appointment.AppointmentService;
import com.konselyavisa.appointment.api.BookAppointmentRequest;
import com.konselyavisa.appointment.api.CreateSlotRequest;
import com.konselyavisa.catalog.CatalogIds;
import com.konselyavisa.catalog.api.CreateProcedureRequest;
import com.konselyavisa.catalog.api.UpdateProcedureVersionRequest;
import com.konselyavisa.catalog.domain.ProcedureCategory;
import com.konselyavisa.catalog.persistence.ProcedureVersionRepository;
import com.konselyavisa.catalog.service.ProcedureService;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.document.DocumentReviewService;
import com.konselyavisa.document.DocumentService;
import com.konselyavisa.document.api.DocumentResponse;
import com.konselyavisa.document.api.DocumentReviewRequest;
import com.konselyavisa.document.domain.DocumentStatus;
import com.konselyavisa.dossier.api.ApplicantRequest;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.dossier.api.CreateCaseRequest;
import com.konselyavisa.organization.DemoOrganization;
import com.konselyavisa.outbox.domain.OutboxEvent;
import com.konselyavisa.outbox.domain.OutboxEventTypes;
import com.konselyavisa.outbox.domain.OutboxStatus;
import com.konselyavisa.outbox.persistence.OutboxEventRepository;
import com.konselyavisa.payment.PaymentService;
import com.konselyavisa.payment.api.OrderResponse;
import com.konselyavisa.payment.domain.OrderStatus;
import com.konselyavisa.tenancy.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
class CaseCompletionIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("konselyavisa")
            .withUsername("konselyavisa")
            .withPassword("konselyavisa");

    @Container
    @SuppressWarnings("resource")
    static final GenericContainer<?> MINIO = new GenericContainer<>("minio/minio:latest")
            .withEnv("MINIO_ROOT_USER", "minio")
            .withEnv("MINIO_ROOT_PASSWORD", "minioDevPass1")
            .withCommand("server", "/data")
            .withCreateContainerCmdModifier(cmd -> cmd.withUser("0"))
            .withTmpFs(Map.of("/data", "rw,size=2g"))
            .withExposedPorts(9000)
            .waitingFor(Wait.forHttp("/minio/health/live").forPort(9000));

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
        registry.add(
                "konselyavisa.storage.endpoint",
                () -> "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000));
        registry.add("konselyavisa.storage.access-key", () -> "minio");
        registry.add("konselyavisa.storage.secret-key", () -> "minioDevPass1");
        registry.add("konselyavisa.storage.bucket", () -> "konselyavisa-docs");
        registry.add("konselyavisa.storage.auto-create-bucket", () -> "true");
    }

    @Autowired
    private CaseService caseService;

    @Autowired
    private CaseCompletionService caseCompletionService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private DocumentReviewService documentReviewService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcedureService procedureService;

    @Autowired
    private ProcedureVersionRepository procedureVersionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void authenticateAgent() {
        TenantContext.setOrganizationId(DemoOrganization.ID);
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("agent-it")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_AGENT"))));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void visaFranceGuineaBissauClosesOnceAndWritesPendingOutbox() {
        CaseResponse created = createVisa("close@example.com");
        DocumentResponse firstPassport = upload(created.id(), "PASSPORT", new byte[] {1, 2, 3});
        DocumentResponse secondPassport = upload(created.id(), "PASSPORT", new byte[] {4, 5, 6});
        DocumentResponse replaced = documentService.list(created.id()).stream()
                .filter(document -> document.id().equals(firstPassport.id()))
                .findFirst()
                .orElseThrow();
        assertThat(replaced.status()).isEqualTo(DocumentStatus.REPLACED);
        assertThat(secondPassport.status()).isEqualTo(DocumentStatus.UPLOADED);

        documentReviewService.accept(created.id(), secondPassport.id());
        documentReviewService.accept(created.id(), upload(created.id(), "PHOTO", new byte[] {7, 8}).id());

        assertMessageKey(() -> caseCompletionService.complete(created.id()), "error.case.payment_pending");

        OrderResponse order = paymentService.createCheckout(created.id());
        paymentService.handleWebhook(
                "MOCK",
                Map.of(
                        "providerReference", order.payment().providerReference(),
                        "idempotencyKey", "visa-close-" + created.id(),
                        "event", "payment.completed"));
        TenantContext.setOrganizationId(DemoOrganization.ID);

        assertMessageKey(() -> caseCompletionService.complete(created.id()), "error.case.appointment_pending");

        Instant start = Instant.now().plus(4, ChronoUnit.DAYS);
        var slot = appointmentService.createSlot(new CreateSlotRequest(
                start,
                start.plus(20, ChronoUnit.MINUTES),
                2,
                Map.of("fr", "Consulat", "pt", "Consulado", "en", "Consulate")));
        appointmentService.book(created.id(), new BookAppointmentRequest(slot.id()));

        CaseResponse closed = caseCompletionService.complete(created.id());
        assertThat(closed.status()).isEqualTo(CaseStatus.COMPLETED);
        assertThat(closed.nextAction()).isEqualTo(CaseNextAction.NONE);

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<OutboxEvent> events = template.execute(status ->
                outboxEventRepository.findByAggregateIdAndEventTypeOrderByCreatedAtAsc(
                        created.id(), OutboxEventTypes.CASE_COMPLETED));
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(events.getFirst().getPayload())
                .containsEntry("reference", created.reference())
                .containsEntry("status", "COMPLETED")
                .doesNotContainKey("passportNumber");

        assertMessageKey(() -> caseCompletionService.complete(created.id()), "error.case.already_closed");

        TenantContext.setOrganizationId(UUID.randomUUID());
        assertMessageKey(() -> caseService.getById(created.id()), "error.case.not_found");
        assertMessageKey(() -> caseCompletionService.complete(created.id()), "error.case.not_found");
    }

    @Test
    void rejectedDocumentBlocksClosureEvenAfterPaymentAndAppointment() {
        CaseResponse created = createVisa("reject@example.com");
        DocumentResponse passport = upload(created.id(), "PASSPORT", new byte[] {9});
        documentReviewService.reject(created.id(), passport.id(), new DocumentReviewRequest("document.correction.mismatch"));
        documentReviewService.accept(created.id(), upload(created.id(), "PHOTO", new byte[] {8}).id());
        pay(created);
        book(created.id());

        assertMessageKey(() -> caseCompletionService.complete(created.id()), "error.case.documents_pending");
        assertThat(caseService.getById(created.id()).status()).isEqualTo(CaseStatus.IN_PROGRESS);
    }

    @Test
    void cancelBlocksUploadAndPayment() {
        CaseResponse created = createVisa("cancel@example.com");
        CaseResponse cancelled = caseCompletionService.cancel(created.id());
        assertThat(cancelled.status()).isEqualTo(CaseStatus.CANCELLED);

        assertMessageKey(
                () -> upload(created.id(), "PASSPORT", new byte[] {1}), "error.case.not_modifiable");
        assertMessageKey(() -> paymentService.createCheckout(created.id()), "error.case.not_modifiable");

        CaseResponse payable = createVisa("cancel-pay@example.com");
        OrderResponse order = paymentService.createCheckout(payable.id());
        caseCompletionService.cancel(payable.id());
        paymentService.handleWebhook(
                "MOCK",
                Map.of(
                        "providerReference", order.payment().providerReference(),
                        "idempotencyKey", "visa-cancel-pay-" + payable.id(),
                        "event", "payment.completed"));
        TenantContext.setOrganizationId(DemoOrganization.ID);
        assertThat(paymentService.listByCase(payable.id()).getFirst().status()).isNotEqualTo(OrderStatus.PAID);
        assertThat(caseService.getById(payable.id()).status()).isEqualTo(CaseStatus.CANCELLED);
        assertMessageKey(() -> caseCompletionService.complete(created.id()), "error.case.not_modifiable");
        assertMessageKey(() -> caseCompletionService.cancel(created.id()), "error.case.already_closed");

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<OutboxEvent> events = template.execute(status ->
                outboxEventRepository.findByAggregateIdAndEventTypeOrderByCreatedAtAsc(
                        created.id(), OutboxEventTypes.CASE_CANCELLED));
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(events.getFirst().getPayload())
                .containsEntry("reference", created.reference())
                .containsEntry("status", "CANCELLED")
                .doesNotContainKey("passportNumber");
    }

    @Test
    void zeroTariffWithoutAppointmentClosesAfterAcceptedDocuments() {
        var procedure = procedureService.create(new CreateProcedureRequest(
                "REMOTE_ZERO_FEE_IT",
                CatalogIds.FRANCE,
                CatalogIds.GUINEA_BISSAU,
                ProcedureCategory.EVISA,
                Map.of("fr", "eVisa gratuit", "pt", "eVisa gratuito", "en", "Free eVisa"),
                Map.of("fr", "Clôture sans paiement ni rendez-vous"),
                Map.of("==", List.of(Map.of("var", "nationality"), "PT")),
                List.of(Map.of(
                        "code",
                        "PASSPORT",
                        "required",
                        true,
                        "labelI18n",
                        Map.of("fr", "Passeport", "pt", "Passaporte", "en", "Passport")))));
        var draft = procedure.versions().getFirst();
        procedureService.updateVersion(
                procedure.id(), draft.id(), new UpdateProcedureVersionRequest(null, null, null, false));
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            var version = procedureVersionRepository.findById(draft.id()).orElseThrow();
            version.setPricing(Map.of("currency", "EUR", "amountMinor", 0));
            procedureVersionRepository.save(version);
        });
        procedureService.publish(procedure.id(), draft.id());

        CaseResponse created = caseService.create(new CreateCaseRequest(
                procedure.id(),
                new ApplicantRequest("zero-fee@example.com", "Awa", Map.of("nationality", "PT"))));
        DocumentResponse passport = upload(created.id(), "PASSPORT", new byte[] {1, 2});
        documentReviewService.accept(created.id(), passport.id());

        CaseResponse closed = caseCompletionService.complete(created.id());
        assertThat(closed.status()).isEqualTo(CaseStatus.COMPLETED);
        assertThat(closed.nextAction()).isEqualTo(CaseNextAction.NONE);
    }

    private void pay(CaseResponse created) {
        OrderResponse order = paymentService.createCheckout(created.id());
        paymentService.handleWebhook(
                "MOCK",
                Map.of(
                        "providerReference", order.payment().providerReference(),
                        "idempotencyKey", "visa-pay-" + created.id(),
                        "event", "payment.completed"));
        TenantContext.setOrganizationId(DemoOrganization.ID);
    }

    private void book(UUID caseId) {
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS);
        var slot = appointmentService.createSlot(new CreateSlotRequest(
                start,
                start.plus(20, ChronoUnit.MINUTES),
                1,
                Map.of("fr", "Consulat", "pt", "Consulado", "en", "Consulate")));
        appointmentService.book(caseId, new BookAppointmentRequest(slot.id()));
    }

    private DocumentResponse upload(UUID caseId, String code, byte[] content) {
        return documentService.upload(
                caseId, code, new MockMultipartFile("file", code.toLowerCase() + ".jpg", "image/jpeg", content));
    }

    private CaseResponse createVisa(String email) {
        return caseService.create(new CreateCaseRequest(
                CatalogIds.VISA_TOURISM_FR_GW,
                new ApplicantRequest(email, "Awa", Map.of("nationality", "PT", "passportValidityMonths", 12))));
    }

    private static void assertMessageKey(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String messageKey) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo(messageKey);
    }
}
