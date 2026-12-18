package com.konselyavisa.dossier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.konselyavisa.appointment.domain.AppointmentStatus;
import com.konselyavisa.appointment.persistence.CaseAppointmentRepository;
import com.konselyavisa.catalog.domain.ProcedureVersion;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.document.domain.CaseDocument;
import com.konselyavisa.document.domain.DocumentStatus;
import com.konselyavisa.document.persistence.CaseDocumentRepository;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.outbox.OutboxAppender;
import com.konselyavisa.payment.domain.CaseOrder;
import com.konselyavisa.payment.domain.OrderStatus;
import com.konselyavisa.payment.persistence.CaseOrderRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class CaseCompletionServiceTest {

    @Mock
    private CaseService caseService;

    @Mock
    private CaseDocumentRepository caseDocumentRepository;

    @Mock
    private CaseOrderRepository caseOrderRepository;

    @Mock
    private CaseAppointmentRepository caseAppointmentRepository;

    @Mock
    private OutboxAppender outboxAppender;

    @Mock
    private CaseResponseAssembler caseResponseAssembler;

    private CaseCompletionService service;
    private UUID caseId;
    private CaseFile caseFile;

    @BeforeEach
    void setUp() {
        caseId = UUID.randomUUID();
        caseFile = readyCase();
        service = new CaseCompletionService(
                caseService,
                caseDocumentRepository,
                caseOrderRepository,
                caseAppointmentRepository,
                outboxAppender,
                caseResponseAssembler);
        authenticate("ROLE_AGENT");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void completeWritesStatusAndOutboxWhenReady() {
        when(caseService.requireAccessibleForUpdate(caseId)).thenReturn(caseFile);
        stubReady();
        CaseResponse mapped = org.mockito.Mockito.mock(CaseResponse.class);
        when(caseResponseAssembler.toResponse(caseFile)).thenReturn(mapped);

        assertThat(service.complete(caseId)).isSameAs(mapped);
        assertThat(caseFile.getStatus()).isEqualTo(CaseStatus.COMPLETED);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outboxAppender).appendCaseCompleted(eq(caseId), payload.capture());
        assertThat(payload.getValue())
                .containsEntry("reference", "KV-2026-0001")
                .containsEntry("status", "COMPLETED")
                .doesNotContainKey("passportNumber");
    }

    @Test
    void completeRejectsASecondCall() {
        caseFile.setStatus(CaseStatus.COMPLETED);
        when(caseService.requireAccessibleForUpdate(caseId)).thenReturn(caseFile);

        assertThatThrownBy(() -> service.complete(caseId))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.already_closed");
        verify(outboxAppender, never()).appendCaseCompleted(any(), any());
    }

    @Test
    void completeRejectsUnacceptedDocumentUnpaidOrderAndMissingAppointment() {
        when(caseService.requireAccessibleForUpdate(caseId)).thenReturn(caseFile);
        CaseDocument uploaded = acceptedPassport();
        uploaded.setStatus(DocumentStatus.UPLOADED);
        when(caseDocumentRepository.findByCaseFile_IdOrderByCreatedAtAsc(caseId)).thenReturn(List.of(uploaded));

        assertThatThrownBy(() -> service.complete(caseId))
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.documents_pending");

        when(caseDocumentRepository.findByCaseFile_IdOrderByCreatedAtAsc(caseId))
                .thenReturn(List.of(acceptedPassport()));
        when(caseOrderRepository.findByCaseFile_IdOrderByCreatedAtDesc(caseId))
                .thenReturn(List.of(order(OrderStatus.PENDING_PAYMENT)));

        assertThatThrownBy(() -> service.complete(caseId))
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.payment_pending");

        when(caseOrderRepository.findByCaseFile_IdOrderByCreatedAtDesc(caseId))
                .thenReturn(List.of(order(OrderStatus.PAID)));
        when(caseAppointmentRepository.existsByCaseFile_IdAndStatus(caseId, AppointmentStatus.BOOKED))
                .thenReturn(false);

        assertThatThrownBy(() -> service.complete(caseId))
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.appointment_pending");
        verify(outboxAppender, never()).appendCaseCompleted(any(), any());
    }

    @Test
    void completeIgnoresReplacedDocumentWhenLatestIsAccepted() {
        when(caseService.requireAccessibleForUpdate(caseId)).thenReturn(caseFile);
        CaseDocument replaced = acceptedPassport();
        replaced.setStatus(DocumentStatus.REPLACED);
        replaced.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        CaseDocument accepted = acceptedPassport();
        accepted.setCreatedAt(Instant.parse("2026-02-01T00:00:00Z"));
        when(caseDocumentRepository.findByCaseFile_IdOrderByCreatedAtAsc(caseId))
                .thenReturn(List.of(replaced, accepted));
        when(caseOrderRepository.findByCaseFile_IdOrderByCreatedAtDesc(caseId))
                .thenReturn(List.of(order(OrderStatus.PAID)));
        when(caseAppointmentRepository.existsByCaseFile_IdAndStatus(caseId, AppointmentStatus.BOOKED))
                .thenReturn(true);
        when(caseResponseAssembler.toResponse(caseFile)).thenReturn(org.mockito.Mockito.mock(CaseResponse.class));

        service.complete(caseId);

        assertThat(caseFile.getStatus()).isEqualTo(CaseStatus.COMPLETED);
    }

    @Test
    void cancelBlocksFurtherClosureAndDoesNotEmitCompletion() {
        when(caseService.requireAccessibleForUpdate(caseId)).thenReturn(caseFile);
        when(caseResponseAssembler.toResponse(caseFile)).thenReturn(org.mockito.Mockito.mock(CaseResponse.class));

        service.cancel(caseId);

        assertThat(caseFile.getStatus()).isEqualTo(CaseStatus.CANCELLED);
        verify(outboxAppender, never()).appendCaseCompleted(any(), any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(outboxAppender).appendCaseCancelled(eq(caseId), payload.capture());
        assertThat(payload.getValue())
                .containsEntry("reference", "KV-2026-0001")
                .containsEntry("status", "CANCELLED")
                .doesNotContainKey("passportNumber");

        assertThatThrownBy(() -> service.cancel(caseId))
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.already_closed");
        assertThatThrownBy(() -> service.complete(caseId))
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.case.not_modifiable");
    }

    @Test
    void completeSkipsPaymentAndAppointmentWhenVersionDoesNotRequireThem() {
        caseFile.getProcedureVersion().setPricing(Map.of("currency", "EUR", "amountMinor", 0));
        caseFile.getProcedureVersion().setAppointmentRequired(false);
        when(caseService.requireAccessibleForUpdate(caseId)).thenReturn(caseFile);
        when(caseDocumentRepository.findByCaseFile_IdOrderByCreatedAtAsc(caseId))
                .thenReturn(List.of(acceptedPassport()));
        when(caseResponseAssembler.toResponse(caseFile)).thenReturn(org.mockito.Mockito.mock(CaseResponse.class));

        service.complete(caseId);

        assertThat(caseFile.getStatus()).isEqualTo(CaseStatus.COMPLETED);
        verify(caseOrderRepository, never()).findByCaseFile_IdOrderByCreatedAtDesc(any());
        verify(caseAppointmentRepository, never()).existsByCaseFile_IdAndStatus(any(), any());
    }

    @Test
    void citizenCannotCloseACase() {
        authenticate("ROLE_CITIZEN");

        assertThatThrownBy(() -> service.complete(caseId))
                .extracting(ex -> ((BusinessException) ex).getMessageKey())
                .isEqualTo("error.access.denied");
        verify(caseService, never()).requireAccessibleForUpdate(any());
    }

    private void stubReady() {
        when(caseDocumentRepository.findByCaseFile_IdOrderByCreatedAtAsc(caseId))
                .thenReturn(List.of(acceptedPassport()));
        when(caseOrderRepository.findByCaseFile_IdOrderByCreatedAtDesc(caseId))
                .thenReturn(List.of(order(OrderStatus.PAID)));
        when(caseAppointmentRepository.existsByCaseFile_IdAndStatus(caseId, AppointmentStatus.BOOKED))
                .thenReturn(true);
    }

    private CaseFile readyCase() {
        ProcedureVersion version = new ProcedureVersion();
        version.setDocumentRequirements(List.of(Map.of("code", "PASSPORT", "required", true)));
        version.setPricing(Map.of("currency", "EUR", "amountMinor", 8500));
        version.setAppointmentRequired(true);
        CaseFile file = new CaseFile();
        file.setId(caseId);
        file.setStatus(CaseStatus.IN_PROGRESS);
        file.setReference("KV-2026-0001");
        file.setProcedureVersion(version);
        return file;
    }

    private CaseDocument acceptedPassport() {
        CaseDocument document = new CaseDocument();
        document.setRequirementCode("PASSPORT");
        document.setStatus(DocumentStatus.ACCEPTED);
        document.setCreatedAt(Instant.parse("2026-03-01T00:00:00Z"));
        return document;
    }

    private static CaseOrder order(OrderStatus status) {
        CaseOrder order = new CaseOrder();
        order.setStatus(status);
        return order;
    }

    private static void authenticate(String role) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("agent-1")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority(role))));
    }
}
