package com.konselyavisa.document;

import com.konselyavisa.document.api.DocumentMapper;
import com.konselyavisa.document.api.DocumentResponse;
import com.konselyavisa.document.crypto.ExtractedFieldsCrypto;
import com.konselyavisa.document.domain.CaseDocument;
import com.konselyavisa.identity.CurrentUser;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class DocumentResponseFactory {

    private final DocumentMapper documentMapper;
    private final ExtractedFieldsCrypto extractedFieldsCrypto;

    public DocumentResponseFactory(DocumentMapper documentMapper, ExtractedFieldsCrypto extractedFieldsCrypto) {
        this.documentMapper = documentMapper;
        this.extractedFieldsCrypto = extractedFieldsCrypto;
    }

    public DocumentResponse toResponse(CaseDocument document) {
        Map<String, String> fields = Map.of();
        if (!document.isContentPurged()
                && !CurrentUser.isSelfScoped()
                && !CurrentUser.isCompanyWorkspace()) {
            fields = extractedFieldsCrypto.decrypt(document.getExtractedFieldsCipher());
        }
        DocumentResponse response = documentMapper.toResponse(document).withExtractedFields(fields);
        if (!document.isContentPurged()) {
            return response;
        }
        return new DocumentResponse(
                response.id(),
                response.caseId(),
                response.requirementCode(),
                "purged",
                response.contentType(),
                0L,
                "",
                response.status(),
                response.duplicateHash(),
                response.reviewMessageKey(),
                Map.of(),
                response.documentValidations(),
                response.aiConfidence(),
                response.extractionSource(),
                response.createdAt());
    }
}
