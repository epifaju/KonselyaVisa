package com.konselyavisa.dossier;

import com.konselyavisa.appointment.domain.AppointmentStatus;
import com.konselyavisa.appointment.persistence.CaseAppointmentRepository;
import com.konselyavisa.catalog.VersionClosurePolicy;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.document.domain.CaseDocument;
import com.konselyavisa.document.domain.DocumentStatus;
import com.konselyavisa.document.persistence.CaseDocumentRepository;
import com.konselyavisa.dossier.api.CaseResponse;
import com.konselyavisa.identity.CurrentUser;
import com.konselyavisa.outbox.OutboxAppender;
import com.konselyavisa.payment.domain.CaseOrder;
import com.konselyavisa.payment.domain.OrderStatus;
import com.konselyavisa.payment.persistence.CaseOrderRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CaseCompletionService {

    private final CaseService caseService;
    private final CaseDocumentRepository caseDocumentRepository;
    private final CaseOrderRepository caseOrderRepository;
    private final CaseAppointmentRepository caseAppointmentRepository;
    private final OutboxAppender outboxAppender;
    private final CaseResponseAssembler caseResponseAssembler;

    public CaseCompletionService(
            CaseService caseService,
            CaseDocumentRepository caseDocumentRepository,
            CaseOrderRepository caseOrderRepository,
            CaseAppointmentRepository caseAppointmentRepository,
            OutboxAppender outboxAppender,
            CaseResponseAssembler caseResponseAssembler) {
        this.caseService = caseService;
        this.caseDocumentRepository = caseDocumentRepository;
        this.caseOrderRepository = caseOrderRepository;
        this.caseAppointmentRepository = caseAppointmentRepository;
        this.outboxAppender = outboxAppender;
        this.caseResponseAssembler = caseResponseAssembler;
    }

    @Transactional
    public CaseResponse complete(UUID caseId) {
        assertStaff();
        CaseFile caseFile = caseService.requireAccessibleForUpdate(caseId);
        if (caseFile.getStatus() == CaseStatus.COMPLETED) {
            throw BusinessException.conflict("error.case.already_closed");
        }
        if (caseFile.getStatus() == CaseStatus.CANCELLED) {
            throw BusinessException.badRequest("error.case.not_modifiable");
        }
        assertReady(caseFile);
        caseFile.setStatus(CaseStatus.COMPLETED);
        outboxAppender.appendCaseCompleted(caseFile.getId(), completedPayload(caseFile));
        return caseResponseAssembler.toResponse(caseFile);
    }

    @Transactional
    public CaseResponse cancel(UUID caseId) {
        assertStaff();
        CaseFile caseFile = caseService.requireAccessibleForUpdate(caseId);
        if (caseFile.getStatus() == CaseStatus.CANCELLED) {
            throw BusinessException.conflict("error.case.already_closed");
        }
        if (caseFile.getStatus() == CaseStatus.COMPLETED) {
            throw BusinessException.badRequest("error.case.not_modifiable");
        }
        caseFile.setStatus(CaseStatus.CANCELLED);
        outboxAppender.appendCaseCancelled(caseFile.getId(), cancelledPayload(caseFile));
        return caseResponseAssembler.toResponse(caseFile);
    }

    private void assertReady(CaseFile caseFile) {
        List<CaseDocument> documents =
                caseDocumentRepository.findByCaseFile_IdOrderByCreatedAtAsc(caseFile.getId());
        Map<String, CaseDocument> latestByCode = latestDocuments(documents);
        for (String code : CaseRequirementCatalog.requiredCodes(caseFile.getProcedureVersion())) {
            CaseDocument document = latestByCode.get(code);
            if (document == null || document.getStatus() != DocumentStatus.ACCEPTED) {
                throw BusinessException.badRequest("error.case.documents_pending");
            }
        }
        if (VersionClosurePolicy.paymentRequired(caseFile.getProcedureVersion())) {
            boolean paid = caseOrderRepository.findByCaseFile_IdOrderByCreatedAtDesc(caseFile.getId()).stream()
                    .anyMatch(order -> order.getStatus() == OrderStatus.PAID);
            if (!paid) {
                throw BusinessException.badRequest("error.case.payment_pending");
            }
        }
        if (VersionClosurePolicy.appointmentRequired(caseFile.getProcedureVersion())
                && !caseAppointmentRepository.existsByCaseFile_IdAndStatus(
                        caseFile.getId(), AppointmentStatus.BOOKED)) {
            throw BusinessException.badRequest("error.case.appointment_pending");
        }
    }

    private static Map<String, CaseDocument> latestDocuments(List<CaseDocument> documents) {
        Map<String, CaseDocument> latest = new LinkedHashMap<>();
        documents.stream()
                .sorted(Comparator.comparing(CaseDocument::getCreatedAt, Comparator.nullsFirst(Instant::compareTo)))
                .forEach(document -> latest.put(document.getRequirementCode(), document));
        return latest;
    }

    private static Map<String, Object> completedPayload(CaseFile caseFile) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("caseId", caseFile.getId().toString());
        payload.put("reference", caseFile.getReference());
        payload.put("status", CaseStatus.COMPLETED.name());
        return payload;
    }

    private static Map<String, Object> cancelledPayload(CaseFile caseFile) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("caseId", caseFile.getId().toString());
        payload.put("reference", caseFile.getReference());
        payload.put("status", CaseStatus.CANCELLED.name());
        return payload;
    }

    private static void assertStaff() {
        if (CurrentUser.hasRole("AGENT")
                || CurrentUser.hasRole("SUPERVISOR")
                || CurrentUser.hasRole("BUSINESS_ADMIN")
                || CurrentUser.hasRole("PLATFORM_ADMIN")) {
            return;
        }
        throw BusinessException.forbidden("error.access.denied");
    }
}
