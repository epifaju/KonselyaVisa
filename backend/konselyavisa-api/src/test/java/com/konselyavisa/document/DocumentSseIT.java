package com.konselyavisa.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.konselyavisa.catalog.CatalogIds;
import com.konselyavisa.document.api.DocumentResponse;
import com.konselyavisa.document.domain.DocumentAccessAction;
import com.konselyavisa.document.persistence.CaseDocumentRepository;
import com.konselyavisa.document.persistence.DocumentAccessLogRepository;
import com.konselyavisa.document.storage.MinioTestContainers;
import com.konselyavisa.document.storage.ObjectStorage;
import com.konselyavisa.document.storage.StorageProperties;
import com.konselyavisa.dossier.CaseService;
import com.konselyavisa.dossier.api.ApplicantRequest;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.dossier.api.CreateCaseRequest;
import com.konselyavisa.organization.DemoOrganization;
import com.konselyavisa.tenancy.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
class DocumentSseIT {

    private static final String CITIZEN_SUBJECT = "citizen-sse-it";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("konselyavisa")
            .withUsername("konselyavisa")
            .withPassword("konselyavisa");

    @Container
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
        registry.add("konselyavisa.storage.access-key", () -> MinioTestContainers.ROOT_USER);
        registry.add("konselyavisa.storage.secret-key", () -> MinioTestContainers.ROOT_PASSWORD);
        registry.add("konselyavisa.storage.bucket", () -> "konselyavisa-docs");
        registry.add("konselyavisa.storage.auto-create-bucket", () -> "true");
    }

    @Autowired
    private CaseService caseService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private ObjectStorage objectStorage;

    @Autowired
    private S3Client s3Client;

    @Autowired
    private StorageProperties storageProperties;

    @Autowired
    private CaseDocumentRepository caseDocumentRepository;

    @Autowired
    private DocumentAccessLogRepository documentAccessLogRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TestSecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void uploadEncryptsObjectAndProxiedDownloadRequiresJwtAndWritesAccessLog() throws Exception {
        authenticateCitizen();
        TenantContext.setOrganizationId(DemoOrganization.ID);
        CaseResponse created = caseService.create(new CreateCaseRequest(
                CatalogIds.VISA_TOURISM_FR_GW,
                new ApplicantRequest(
                        "sse@example.com", "Awa", Map.of("nationality", "PT", "passportValidityMonths", 12))));
        byte[] payload = new byte[] {1, 2, 3, 4, 5, 42};
        DocumentResponse uploaded = documentService.upload(
                created.id(), "PASSPORT", new MockMultipartFile("file", "scan.jpg", "image/jpeg", payload));

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        String storageKey = template.execute(
                status -> caseDocumentRepository.findById(uploaded.id()).orElseThrow().getStorageKey());

        HeadObjectResponse head = s3Client.headObject(HeadObjectRequest.builder()
                .bucket(storageProperties.getBucket())
                .key(storageKey)
                .build());
        assertThat(head.serverSideEncryption()).isEqualTo(ServerSideEncryption.AES256);
        assertThat(objectStorage.get(storageKey)).isEqualTo(payload);

        Long logsBefore = countAccessLogs(template);

        SecurityContextHolder.clearContext();
        TestSecurityContextHolder.clearContext();
        TenantContext.clear();
        mockMvc.perform(get("/api/v1/cases/{caseId}/documents/{documentId}/content", created.id(), uploaded.id())
                        .with(anonymous()))
                .andExpect(status().isUnauthorized());

        TenantContext.setOrganizationId(DemoOrganization.ID);
        assertThat(countAccessLogs(template)).isEqualTo(logsBefore);

        mockMvc.perform(get("/api/v1/cases/{caseId}/documents/{documentId}/content", created.id(), uploaded.id())
                        .with(jwt().jwt(token -> token.subject(CITIZEN_SUBJECT)
                                        .claim("organization_id", DemoOrganization.ID.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_CITIZEN"))))
                .andExpect(status().isOk())
                .andExpect(content().bytes(payload));

        TenantContext.setOrganizationId(DemoOrganization.ID);
        assertThat(countAccessLogs(template)).isEqualTo(logsBefore + 1);
        DocumentAccessAction action = template.execute(
                status -> documentAccessLogRepository.findAll().getLast().getAction());
        assertThat(action).isEqualTo(DocumentAccessAction.DOWNLOAD);
    }

    private Long countAccessLogs(TransactionTemplate template) {
        return template.execute(status -> documentAccessLogRepository.count());
    }

    private static void authenticateCitizen() {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(CITIZEN_SUBJECT)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("organization_id", DemoOrganization.ID.toString())
                .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(
                        jwt, List.of(new SimpleGrantedAuthority("ROLE_CITIZEN"))));
    }
}
