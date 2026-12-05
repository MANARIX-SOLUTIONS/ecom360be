package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminBusinessFeatureResponse;
import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.ResourceNotFoundException;
import com.ecom360.tenant.application.service.SubscriptionService;
import com.ecom360.tenant.domain.model.BusinessFeatureOverride;
import com.ecom360.tenant.domain.model.Plan;
import com.ecom360.tenant.domain.model.PlanFeatures;
import com.ecom360.tenant.domain.repository.BusinessFeatureOverrideRepository;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminBusinessFeatureService {

  private final BusinessRepository businessRepository;
  private final BusinessFeatureOverrideRepository overrideRepository;
  private final SubscriptionService subscriptionService;
  private final AuditLogService auditLogService;

  public AdminBusinessFeatureService(
      BusinessRepository businessRepository,
      BusinessFeatureOverrideRepository overrideRepository,
      SubscriptionService subscriptionService,
      AuditLogService auditLogService) {
    this.businessRepository = businessRepository;
    this.overrideRepository = overrideRepository;
    this.subscriptionService = subscriptionService;
    this.auditLogService = auditLogService;
  }

  public List<AdminBusinessFeatureResponse> list(UUID businessId, UserPrincipal principal) {
    requirePlatformAdmin(principal);
    requireBusiness(businessId);
    return snapshot(businessId);
  }

  @Transactional
  public List<AdminBusinessFeatureResponse> replace(
      UUID businessId, Map<String, Boolean> overrides, UserPrincipal principal) {
    requirePlatformAdmin(principal);
    requireBusiness(businessId);
    Map<String, Boolean> desired = overrides == null ? Map.of() : overrides;
    for (Map.Entry<String, Boolean> entry : desired.entrySet()) {
      if (entry.getValue() != null && !PlanFeatures.known(entry.getKey())) {
        throw new IllegalArgumentException("Fonctionnalité inconnue : " + entry.getKey());
      }
    }
    overrideRepository.deleteByBusinessId(businessId);
    overrideRepository.flush();
    for (Map.Entry<String, Boolean> entry : desired.entrySet()) {
      if (entry.getValue() == null) continue;
      BusinessFeatureOverride row = new BusinessFeatureOverride();
      row.setBusinessId(businessId);
      row.setFeatureKey(entry.getKey());
      row.setEnabled(entry.getValue());
      overrideRepository.save(row);
    }
    auditLogService.log(
        businessId,
        principal.userId(),
        "BUSINESS_FEATURES_UPDATED",
        "Business",
        businessId,
        Map.of(
            "overrides",
            desired.entrySet().stream()
                .filter(entry -> entry.getValue() != null)
                .collect(
                    java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue))),
        null);
    return snapshot(businessId);
  }

  private List<AdminBusinessFeatureResponse> snapshot(UUID businessId) {
    Plan plan = subscriptionService.getPlanForBusiness(businessId).orElse(null);
    Map<String, Boolean> overrides = new HashMap<>();
    for (BusinessFeatureOverride row : overrideRepository.findByBusinessId(businessId)) {
      overrides.put(row.getFeatureKey(), Boolean.TRUE.equals(row.getEnabled()));
    }
    return PlanFeatures.ALL.stream()
        .map(
            definition -> {
              boolean planEnabled = PlanFeatures.onPlan(plan, definition.key());
              Boolean override =
                  overrides.containsKey(definition.key()) ? overrides.get(definition.key()) : null;
              return new AdminBusinessFeatureResponse(
                  definition.key(),
                  definition.label(),
                  planEnabled,
                  override,
                  PlanFeatures.effective(plan, override, definition.key()));
            })
        .toList();
  }

  private void requireBusiness(UUID businessId) {
    if (!businessRepository.existsById(businessId)) {
      throw new ResourceNotFoundException("Business", businessId);
    }
  }

  private static void requirePlatformAdmin(UserPrincipal principal) {
    if (principal == null || !principal.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
