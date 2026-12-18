package com.konselyavisa.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.konselyavisa.catalog.CatalogIds;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.document.DocumentExtractionService;
import com.konselyavisa.document.DocumentService;
import com.konselyavisa.document.api.DocumentResponse;
import com.konselyavisa.document.api.SaveDocumentExtractionRequest;
import com.konselyavisa.document.domain.CaseDocument;
import com.konselyavisa.document.persistence.CaseDocumentRepository;
import com.konselyavisa.document.storage.MinioTestContainers;
import com.konselyavisa.document.storage.ObjectStorage;
import com.konselyavisa.dossier.CaseService;
import com.konselyavisa.dossier.api.ApplicantRequest;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.dossier.api.CreateCaseRequest;
import com.konselyavisa.organization.DemoOrganization;
import com.konselyavisa.privacy.domain.OrganizationDpaAgreement;
import com.konselyavisa.privacy.domain.OrganizationDpaStatus;
import com.konselyavisa.privacy.persistence.DocumentRetentionClaimer;
import com.konselyavisa.privacy.persistence.OrganizationDpaAgreementRepository;
import com.konselyavisa.tenancy.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
class DocumentRetentionIT {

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
        registry.add("konselyavisa.privacy.purge-enabled", () -> "true");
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
    private DocumentExtractionService documentExtractionService;

    @Autowired
    private CaseDocumentRepository caseDocumentRepository;

    @Autowired
    private OrganizationDpaAgreementRepository dpaAgreementRepository;

    @Autowired
    private RetentionPurgeService retentionPurgeService;

    @Autowired
    private ObjectStorage objectStorage;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void twoDocumentCodesHaveTwoDeadlinesAndPurgeWaitsUntilDue() {
        lowerDpaFloorToOneDay();
        TenantContext.setOrganizationId(DemoOrganization.ID);
        CaseResponse created = caseService.create(new CreateCaseRequest(
                CatalogIds.VISA_TOURISM_FR_GW,
                new ApplicantRequest(
                        "retention@example.com", "Awa", Map.of("nationality", "PT", "passportValidityMonths", 12))));
        DocumentResponse passport = documentService.upload(
                created.id(),
                "PASSPORT",
                new MockMultipartFile("file", "passeport.jpg", "image/jpeg", new byte[] {1, 2, 3}));
        DocumentResponse photo = documentService.upload(
                created.id(),
                "PHOTO",
                new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[] {4, 5, 6}));

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        CaseDocument passportDoc = template.execute(
                status -> caseDocumentRepository.findById(passport.id()).orElseThrow());
        CaseDocument photoDoc =
                template.execute(status -> caseDocumentRepository.findById(photo.id()).orElseThrow());
        assertThat(passportDoc.getRetentionUntil()).isNotNull();
        assertThat(photoDoc.getRetentionUntil()).isNotNull();
        assertThat(passportDoc.getRetentionUntil()).isAfter(photoDoc.getRetentionUntil().plus(200, ChronoUnit.DAYS));

        retentionPurgeService.purgeDue();
        template.executeWithoutResult(status -> {
            TenantContext.setOrganizationId(DemoOrganization.ID);
            assertThat(caseDocumentRepository.findById(photo.id()).orElseThrow().isContentPurged())
                    .isFalse();
            assertThat(objectStorage.exists(photoDoc.getStorageKey())).isTrue();
        });

        TenantContext.setPlatformAdmin(true);
        TenantContext.setOrganizationId(null);
        template.executeWithoutResult(status -> {
            CaseDocument duePhoto = caseDocumentRepository.findById(photo.id()).orElseThrow();
            duePhoto.setRetentionUntil(Instant.now().minus(1, ChronoUnit.HOURS));
            caseDocumentRepository.saveAndFlush(duePhoto);
        });
        TenantContext.setPlatformAdmin(false);
        TenantContext.setOrganizationId(DemoOrganization.ID);

        retentionPurgeService.purgeDue();
        TenantContext.setOrganizationId(DemoOrganization.ID);
        template.executeWithoutResult(status -> {
            TenantContext.setOrganizationId(DemoOrganization.ID);
            CaseDocument purgedPhoto = caseDocumentRepository.findById(photo.id()).orElseThrow();
            CaseDocument keptPassport = caseDocumentRepository.findById(passport.id()).orElseThrow();
            assertThat(purgedPhoto.isContentPurged()).isTrue();
            assertThat(purgedPhoto.getOriginalFilename()).isEqualTo("purged");
            assertThat(purgedPhoto.getSha256()).isEmpty();
            assertThat(purgedPhoto.getStorageKey()).isNull();
            assertThat(purgedPhoto.getSizeBytes()).isZero();
            assertThat(purgedPhoto.getDocumentValidations()).isEmpty();
            assertThat(keptPassport.isContentPurged()).isFalse();
            assertThat(objectStorage.exists(photoDoc.getStorageKey())).isFalse();
            assertThat(objectStorage.exists(passportDoc.getStorageKey())).isTrue();
        });
        assertThatThrownBy(() -> documentService.download(created.id(), photo.id()))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getMessageKey()).isEqualTo("error.document.content_purged");
                    assertThat(business.getStatus()).isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
                });
        authenticate("agent-retention", "ROLE_AGENT");
        assertThatThrownBy(() -> documentExtractionService.saveManual(
                        created.id(), photo.id(), new SaveDocumentExtractionRequest(Map.of("given_name", "Awa"), null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getMessageKey()).isEqualTo("error.document.content_purged");
                    assertThat(business.getStatus()).isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
                });
    }

    @Test
    void retentionClaimRequiresPlatformAdminElevation() {
        DocumentRetentionClaimer claimer = new DocumentRetentionClaimer();
        org.springframework.test.util.ReflectionTestUtils.setField(
                claimer, "entityManager", entityManager);
        TenantContext.setPlatformAdmin(false);
        TenantContext.setOrganizationId(DemoOrganization.ID);
        assertThatThrownBy(() -> claimer.lockDue(Instant.now(), 10))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("platform-admin elevation");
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

    private void lowerDpaFloorToOneDay() {
        TenantContext.setOrganizationId(DemoOrganization.ID);
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            OrganizationDpaAgreement dpa = dpaAgreementRepository
                    .findByOrganizationIdAndStatus(DemoOrganization.ID, OrganizationDpaStatus.ACTIVE)
                    .orElseThrow();
            dpa.setRetentionDays(1);
            dpaAgreementRepository.saveAndFlush(dpa);
        });
        TenantContext.clear();
    }
}
