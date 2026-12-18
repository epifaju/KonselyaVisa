package com.konselyavisa.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.konselyavisa.audit.api.AuditLogResponse;
import com.konselyavisa.audit.domain.AuditLog;
import com.konselyavisa.audit.persistence.AuditLogRepository;
import com.konselyavisa.catalog.CatalogIds;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.document.DocumentReviewService;
import com.konselyavisa.document.DocumentService;
import com.konselyavisa.document.api.DocumentResponse;
import com.konselyavisa.document.storage.MinioTestContainers;
import com.konselyavisa.dossier.CaseService;
import com.konselyavisa.dossier.api.ApplicantRequest;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.dossier.api.CreateCaseRequest;
import com.konselyavisa.organization.DemoOrganization;
import com.konselyavisa.payment.PaymentService;
import com.konselyavisa.payment.api.OrderResponse;
import com.konselyavisa.tenancy.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
class AuditComplianceIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("konselyavisa")
            .withUsername("konselyavisa")
            .withPassword("konselyavisa");

    @Container
    @SuppressWarnings("resource")
    static final GenericContainer<?> MINIO = MinioTestContainers.create();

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
        registry.add("konselyavisa.storage.sse-startup-check", () -> "false");
    }

    @Autowired
    private CaseService caseService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private DocumentReviewService documentReviewService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void fourActionsWriteAuditRowsWithoutIdentityDetails() {
        authenticate("citizen-audit", "ROLE_CITIZEN");
        TenantContext.setOrganizationId(DemoOrganization.ID);
        CaseResponse created = caseService.create(new CreateCaseRequest(
                CatalogIds.VISA_TOURISM_FR_GW,
                new ApplicantRequest(
                        "audit@example.com", "Awa", Map.of("nationality", "PT", "passportValidityMonths", 12))));
        caseService.getById(created.id());

        DocumentResponse uploaded = documentService.upload(
                created.id(),
                "PASSPORT",
                new MockMultipartFile("file", "passeport.jpg", "image/jpeg", new byte[] {1, 2, 3, 4}));
        documentService.download(created.id(), uploaded.id());

        authenticate("agent-audit", "ROLE_AGENT");
        documentReviewService.accept(created.id(), uploaded.id());

        authenticate("citizen-audit", "ROLE_CITIZEN");
        OrderResponse order = paymentService.createCheckout(created.id());
        paymentService.handleWebhook(
                "MOCK",
                Map.of(
                        "providerReference",
                        order.payment().providerReference(),
                        "idempotencyKey",
                        "evt-audit-pay",
                        "event",
                        "payment.completed"));

        authenticate("supervisor-audit", "ROLE_SUPERVISOR");
        List<AuditLogResponse> rows =
                auditLogService.list(PageRequest.of(0, 50)).content();
        assertThat(rows).extracting(AuditLogResponse::action).contains(
                AuditAction.CASE_VIEWED,
                AuditAction.DOCUMENT_DOWNLOADED,
                AuditAction.DOCUMENT_REVIEWED,
                AuditAction.PAYMENT_CONFIRMED);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.details()).doesNotContainKey("passportNumber");
            assertThat(row.details()).doesNotContainKey("extractedFields");
            assertThat(row.organizationId()).isEqualTo(DemoOrganization.ID);
        });
    }

    @Test
    void recordingPassportNumberIsRejected() {
        TenantContext.setOrganizationId(DemoOrganization.ID);
        assertThatThrownBy(() -> auditLogService.record(
                        AuditAction.CASE_VIEWED, "CASE", UUID.randomUUID(), Map.of("passportNumber", "X123456")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.sensitive_fact_forbidden");
    }

    @Test
    void anotherOrganizationCannotReadAuditRows() {
        TenantContext.setOrganizationId(DemoOrganization.ID);
        auditLogService.record(
                AuditAction.CASE_VIEWED,
                "CASE",
                UUID.randomUUID(),
                Map.of("caseId", UUID.randomUUID().toString()));

        TenantContext.setOrganizationId(UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"));
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<AuditLog> foreign = template.execute(status -> auditLogRepository.findAll());
        assertThat(foreign).isEmpty();
        assertThat(auditLogService.list(PageRequest.of(0, 50)).content()).isEmpty();
    }

    @Test
    void applicationRoleCannotUpdateOrDeleteAuditRows() {
        TenantContext.setOrganizationId(DemoOrganization.ID);
        auditLogService.record(
                AuditAction.CASE_VIEWED,
                "CASE",
                UUID.randomUUID(),
                Map.of("caseId", UUID.randomUUID().toString()));

        TenantContext.setOrganizationId(DemoOrganization.ID);
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> assertThatThrownBy(
                        () -> jdbcTemplate.update("UPDATE audit_logs SET action = 'CASE_VIEWED'"))
                .isInstanceOf(DataAccessException.class));
        TenantContext.setOrganizationId(DemoOrganization.ID);
        template.executeWithoutResult(status -> assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM audit_logs"))
                .isInstanceOf(DataAccessException.class));
    }

    private static void authenticate(String subject, String role) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("organization_id", DemoOrganization.ID.toString())
                .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority(role))));
    }
}
