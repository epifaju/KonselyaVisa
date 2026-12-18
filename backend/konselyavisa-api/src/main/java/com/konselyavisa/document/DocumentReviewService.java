package com.konselyavisa.document;

import com.konselyavisa.audit.AuditAction;
import com.konselyavisa.audit.AuditLogService;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.document.api.DocumentResponse;
import com.konselyavisa.document.api.DocumentReviewRequest;
import com.konselyavisa.document.ReviewMessageKeys;
import com.konselyavisa.document.domain.CaseDocument;
import com.konselyavisa.document.domain.DocumentStatus;
import com.konselyavisa.document.persistence.CaseDocumentRepository;
import com.konselyavisa.dossier.CaseFile;
import com.konselyavisa.dossier.CaseService;
import com.konselyavisa.dossier.CaseStatus;
import com.konselyavisa.identity.CurrentUser;
import com.konselyavisa.outbox.OutboxAppender;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentReviewService {

    private final CaseService caseService;
    private final CaseDocumentRepository caseDocumentRepository;
    private final OutboxAppender outboxAppender;
    private final DocumentResponseFactory documentResponseFactory;
    private final AuditLogService auditLogService;

    public DocumentReviewService(
            CaseService caseService,
            CaseDocumentRepository caseDocumentRepository,
            OutboxAppender outboxAppender,
            DocumentResponseFactory documentResponseFactory,
            AuditLogService auditLogService) {
        this.caseService = caseService;
        this.caseDocumentRepository = caseDocumentRepository;
        this.outboxAppender = outboxAppender;
        this.documentResponseFactory = documentResponseFactory;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public DocumentResponse accept(UUID caseId, UUID documentId) {
        CaseFile caseFile = requireStaffCase(caseId);
        CaseDocument document = requireDocument(caseId, documentId);
        if (document.getStatus() == DocumentStatus.REJECTED || document.getStatus() == DocumentStatus.REPLACED) {
            throw BusinessException.badRequest("error.document.not_reviewable");
        }
        document.setStatus(DocumentStatus.ACCEPTED);
        if (caseFile.getStatus() == CaseStatus.CORRECTION_REQUESTED
                && !caseDocumentRepository.existsByCaseFile_IdAndStatus(
                        caseId, DocumentStatus.CORRECTION_REQUESTED)) {
            caseFile.setStatus(CaseStatus.IN_PROGRESS);
        }
        recordReview(document, "ACCEPTED", "document.accepted");
        return documentResponseFactory.toResponse(document);
    }

    @Transactional
    public DocumentResponse requestCorrection(UUID caseId, UUID documentId, DocumentReviewRequest request) {
        CaseFile caseFile = requireStaffCase(caseId);
        CaseDocument document = requireDocument(caseId, documentId);
        if (document.getStatus() == DocumentStatus.REJECTED) {
            throw BusinessException.badRequest("error.document.not_reviewable");
        }
        document.setStatus(DocumentStatus.CORRECTION_REQUESTED);
        document.setReviewMessageKey(ReviewMessageKeys.fromReason(request.reason()));
        if (caseFile.getStatus() != CaseStatus.CANCELLED && caseFile.getStatus() != CaseStatus.COMPLETED) {
            caseFile.setStatus(CaseStatus.CORRECTION_REQUESTED);
        }
        outboxAppender.appendCorrectionRequested(caseFile.getId(), correctionPayload(document, request.reason()));
        recordReview(document, "CORRECTION_REQUESTED", document.getReviewMessageKey());
        return documentResponseFactory.toResponse(document);
    }

    @Transactional
    public DocumentResponse reject(UUID caseId, UUID documentId, DocumentReviewRequest request) {
        requireStaffCase(caseId);
        CaseDocument document = requireDocument(caseId, documentId);
        if (document.getStatus() == DocumentStatus.ACCEPTED) {
            throw BusinessException.badRequest("error.document.not_reviewable");
        }
        document.setStatus(DocumentStatus.REJECTED);
        document.setReviewMessageKey(ReviewMessageKeys.fromReason(request.reason()));
        outboxAppender.appendCorrectionRequested(document.getCaseFile().getId(), rejectPayload(document, request.reason()));
        recordReview(document, "REJECTED", document.getReviewMessageKey());
        return documentResponseFactory.toResponse(document);
    }

    private void recordReview(CaseDocument document, String decision, String messageKey) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("caseId", document.getCaseFile().getId().toString());
        details.put("documentId", document.getId().toString());
        details.put("requirementCode", document.getRequirementCode());
        details.put("decision", decision);
        details.put("messageKey", messageKey);
        auditLogService.record(AuditAction.DOCUMENT_REVIEWED, "DOCUMENT", document.getId(), details);
    }

    private CaseFile requireStaffCase(UUID caseId) {
        if (CurrentUser.isSelfScoped()) {
            throw BusinessException.forbidden("error.access.denied");
        }
        CaseFile caseFile = caseService.requireAccessible(caseId);
        if (caseFile.getStatus() == CaseStatus.CANCELLED || caseFile.getStatus() == CaseStatus.COMPLETED) {
            throw BusinessException.badRequest("error.case.not_modifiable");
        }
        return caseFile;
    }

    private CaseDocument requireDocument(UUID caseId, UUID documentId) {
        CaseDocument document = caseDocumentRepository
                .findByIdAndCaseFile_Id(documentId, caseId)
                .orElseThrow(() -> BusinessException.notFound("error.document.not_found"));
        if (document.isContentPurged()) {
            throw BusinessException.badRequest("error.document.content_purged");
        }
        return document;
    }

    private static Map<String, Object> correctionPayload(CaseDocument document, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("caseId", document.getCaseFile().getId().toString());
        payload.put("reference", document.getCaseFile().getReference());
        payload.put("documentId", document.getId().toString());
        payload.put("requirementCode", document.getRequirementCode());
        payload.put("reason", reason);
        payload.put("messageKey", document.getReviewMessageKey());
        payload.put("decision", "CORRECTION_REQUESTED");
        return payload;
    }

    private static Map<String, Object> rejectPayload(CaseDocument document, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("caseId", document.getCaseFile().getId().toString());
        payload.put("reference", document.getCaseFile().getReference());
        payload.put("documentId", document.getId().toString());
        payload.put("requirementCode", document.getRequirementCode());
        payload.put("reason", reason);
        payload.put("messageKey", document.getReviewMessageKey());
        payload.put("decision", "REJECTED");
        return payload;
    }
}
