package com.konselyavisa.audit.api;

import com.konselyavisa.audit.AuditLogService;
import com.konselyavisa.common.api.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPERVISOR', 'BUSINESS_ADMIN', 'PLATFORM_ADMIN')")
    public PageResponse<AuditLogResponse> list(@PageableDefault(size = 50) Pageable pageable) {
        return auditLogService.list(pageable);
    }
}
