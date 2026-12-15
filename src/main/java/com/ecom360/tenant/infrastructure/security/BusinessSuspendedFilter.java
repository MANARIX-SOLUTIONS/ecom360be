package com.ecom360.tenant.infrastructure.security;

import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects authenticated merchant requests when the caller's business is suspended. Platform admin
 * routes stay open so the backoffice can reactivate the business.
 */
@Component
public class BusinessSuspendedFilter extends OncePerRequestFilter {

  private static final String ADMIN_PATH = ApiConstants.API_BASE + "/admin";

  private final BusinessRepository businessRepository;
  private final ObjectMapper objectMapper;

  public BusinessSuspendedFilter(BusinessRepository businessRepository, ObjectMapper objectMapper) {
    this.businessRepository = businessRepository;
    this.objectMapper = objectMapper;
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated()) {
      filterChain.doFilter(request, response);
      return;
    }

    Object principal = auth.getPrincipal();
    if (!(principal instanceof UserPrincipal p) || p.businessId() == null) {
      filterChain.doFilter(request, response);
      return;
    }

    // Dual-role platform admins must still reach /admin to reactivate tenants.
    if (p.isPlatformAdmin() || request.getRequestURI().startsWith(ADMIN_PATH)) {
      filterChain.doFilter(request, response);
      return;
    }

    boolean suspended =
        businessRepository.findById(p.businessId()).map(Business::isSuspended).orElse(true);
    if (!suspended) {
      filterChain.doFilter(request, response);
      return;
    }

    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    response
        .getWriter()
        .write(
            objectMapper.writeValueAsString(
                Map.of(
                    "code", "BUSINESS_SUSPENDED", "message", Business.SUSPENDED_ACCESS_MESSAGE)));
  }
}
