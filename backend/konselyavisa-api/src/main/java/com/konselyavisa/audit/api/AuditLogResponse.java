package com.konselyavisa.audit.api;

import com.konselyavisa.audit.AuditAction;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        UUID organizationId,
        String actorSubject,
        AuditAction action,
        String resourceType,
        UUID resourceId,
        Map<String, Object> details,
        Instant createdAt) {}
