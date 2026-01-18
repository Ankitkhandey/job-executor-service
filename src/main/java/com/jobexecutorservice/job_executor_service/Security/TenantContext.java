package com.jobexecutorservice.job_executor_service.Security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class TenantContext {

    public String tenantId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            return "unknown";
        }
        String tenantId = jwt.getClaimAsString("tenant_id");
        return tenantId == null ? "unknown" : tenantId;
    }
}