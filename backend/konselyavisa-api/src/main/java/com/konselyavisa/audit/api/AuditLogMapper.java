package com.konselyavisa.audit.api;

import com.konselyavisa.audit.domain.AuditLog;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AuditLogMapper {

    @Mapping(target = "details", source = "detailsJson")
    AuditLogResponse toResponse(AuditLog log);
}
