package com.konselyavisa.payment.api;

import com.konselyavisa.common.api.ApiResponse;
import com.konselyavisa.common.exception.BusinessException;
import com.konselyavisa.payment.PaymentService;
import com.konselyavisa.payment.provider.PaymentProviderCodes;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/webhooks/{providerCode}")
    public ResponseEntity<ApiResponse<Void>> webhook(
            @PathVariable String providerCode, @RequestBody Map<String, Object> payload) {
        if ("STRIPE".equalsIgnoreCase(providerCode)
                || "CINETPAY".equalsIgnoreCase(providerCode)
                || "PAYDUNYA".equalsIgnoreCase(providerCode)) {
            throw BusinessException.badRequest("error.payment.webhook_invalid");
        }
        if (PaymentProviderCodes.MOCK.equalsIgnoreCase(providerCode) && !isAuthenticatedCaller()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if (PaymentProviderCodes.MOCK.equalsIgnoreCase(providerCode) && !hasKonselyaRole()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        paymentService.handleWebhook(providerCode, payload);
        return ResponseEntity.ok(ApiResponse.ok(null, "payment.webhook_accepted"));
    }

    @PostMapping("/{paymentId}/confirm-mock")
    @PreAuthorize("hasAnyRole('BUSINESS_ADMIN', 'PLATFORM_ADMIN')")
    public ApiResponse<OrderResponse> confirmMock(
            @PathVariable UUID paymentId,
            @RequestParam UUID organizationId) {
        return ApiResponse.ok(paymentService.confirmMock(organizationId, paymentId), "payment.completed");
    }

    @PostMapping("/{paymentId}/confirm-manual")
    @PreAuthorize("hasAnyRole('AGENT', 'SUPERVISOR', 'BUSINESS_ADMIN', 'PLATFORM_ADMIN')")
    public ApiResponse<OrderResponse> confirmManual(@PathVariable UUID paymentId) {
        return ApiResponse.ok(paymentService.confirmManual(paymentId), "payment.completed");
    }

    private static boolean isAuthenticatedCaller() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() != null
                && !"anonymousUser".equals(authentication.getPrincipal());
    }

    private static boolean hasKonselyaRole() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .anyMatch(authority -> authority.equals("ROLE_CITIZEN")
                        || authority.equals("ROLE_COMPANY_USER")
                        || authority.equals("ROLE_AGENT")
                        || authority.equals("ROLE_SUPERVISOR")
                        || authority.equals("ROLE_BUSINESS_ADMIN")
                        || authority.equals("ROLE_PLATFORM_ADMIN"));
    }
}
