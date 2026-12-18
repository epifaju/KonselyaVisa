package com.konselyavisa.identity.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.konselyavisa.audit.AuditLogService;
import com.konselyavisa.audit.api.AuditLogController;
import com.konselyavisa.common.api.PageResponse;
import com.konselyavisa.common.exception.RestExceptionHandler;
import com.konselyavisa.tenancy.web.TenantRequestFilter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AuditLogController.class)
@AutoConfigureMockMvc
@Import({
    SecurityConfig.class,
    KeycloakRealmRoleConverter.class,
    TenantRequestFilter.class,
    RestExceptionHandler.class,
    ApiAuthorizationSliceTest.JwtDecoderConfig.class
})
class AuditAuthorizationSliceTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuditLogService auditLogService;

    @Test
    void citizenCannotListAuditLogs() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CITIZEN"))))
                .andExpect(status().isForbidden());
        verify(auditLogService, never()).list(any());
    }

    @Test
    void agentCannotListAuditLogs() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_AGENT"))))
                .andExpect(status().isForbidden());
        verify(auditLogService, never()).list(any());
    }

    @Test
    void supervisorCanListAuditLogs() throws Exception {
        when(auditLogService.list(any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 0, true, true));
        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_SUPERVISOR"))))
                .andExpect(status().isOk());
        verify(auditLogService).list(any());
    }
}
