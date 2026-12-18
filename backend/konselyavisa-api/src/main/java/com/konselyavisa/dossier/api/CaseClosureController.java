package com.konselyavisa.dossier.api;

import com.konselyavisa.common.api.ApiResponse;
import com.konselyavisa.dossier.CaseCompletionService;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cases/{caseId}")
public class CaseClosureController {

    private final CaseCompletionService caseCompletionService;

    public CaseClosureController(CaseCompletionService caseCompletionService) {
        this.caseCompletionService = caseCompletionService;
    }

    @PostMapping("/complete")
    @PreAuthorize("hasAnyRole('AGENT', 'SUPERVISOR', 'BUSINESS_ADMIN', 'PLATFORM_ADMIN')")
    public ApiResponse<CaseResponse> complete(@PathVariable UUID caseId) {
        return ApiResponse.ok(caseCompletionService.complete(caseId), "case.completed");
    }

    @PostMapping("/cancel")
    @PreAuthorize("hasAnyRole('AGENT', 'SUPERVISOR', 'BUSINESS_ADMIN', 'PLATFORM_ADMIN')")
    public ApiResponse<CaseResponse> cancel(@PathVariable UUID caseId) {
        return ApiResponse.ok(caseCompletionService.cancel(caseId), "case.cancelled");
    }
}
