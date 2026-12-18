package com.konselyavisa.audit;

import com.konselyavisa.audit.api.AuditLogMapper;
import com.konselyavisa.audit.api.AuditLogResponse;
import com.konselyavisa.audit.domain.AuditLog;
import com.konselyavisa.audit.persistence.AuditLogRepository;
import com.konselyavisa.common.api.PageResponse;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.identity.CurrentUser;
import com.konselyavisa.tenancy.TenantContext;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final AuditLogMapper auditLogMapper;

    public AuditLogService(AuditLogRepository auditLogRepository, AuditLogMapper auditLogMapper) {
        this.auditLogRepository = auditLogRepository;
        this.auditLogMapper = auditLogMapper;
    }

    @Transactional
    public void record(AuditAction action, String resourceType, UUID resourceId, Map<String, Object> details) {
        UUID organizationId = TenantContext.getOrganizationId();
        if (organizationId == null) {
            throw BusinessException.forbidden("error.organization.missing");
        }
        AuditLog log = new AuditLog();
        log.setOrganizationId(organizationId);
        log.setActorSubject(CurrentUser.subject());
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setDetailsJson(AuditDetailsGuard.sanitize(details));
        auditLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(Pageable pageable) {
        Pageable capped = pageable.getPageSize() > 100
                ? PageRequest.of(pageable.getPageNumber(), 100, pageable.getSort())
                : pageable;
        return PageResponse.from(
                auditLogRepository.findAllByOrderByCreatedAtDesc(capped).map(auditLogMapper::toResponse));
    }
}
