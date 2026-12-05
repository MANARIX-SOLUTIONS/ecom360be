package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminPlanItem;
import com.ecom360.admin.application.dto.AdminUpdatePlanRequest;
import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.ResourceNotFoundException;
import com.ecom360.shared.infrastructure.cache.CachedLookups;
import com.ecom360.tenant.domain.model.Plan;
import com.ecom360.tenant.domain.model.PlanFeatures;
import com.ecom360.tenant.domain.repository.PlanRepository;
import com.ecom360.tenant.domain.repository.SubscriptionRepository;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminPlanCatalogService {

  private final PlanRepository planRepository;
  private final SubscriptionRepository subscriptionRepository;
  private final AuditLogService auditLogService;
  private final CachedLookups cachedLookups;

  public AdminPlanCatalogService(
      PlanRepository planRepository,
      SubscriptionRepository subscriptionRepository,
      AuditLogService auditLogService,
      CachedLookups cachedLookups) {
    this.planRepository = planRepository;
    this.subscriptionRepository = subscriptionRepository;
    this.auditLogService = auditLogService;
    this.cachedLookups = cachedLookups;
  }

  @Transactional
  public AdminPlanItem update(
      UUID planId, AdminUpdatePlanRequest request, UserPrincipal principal) {
    requirePlatformAdmin(principal);
    Plan plan =
        planRepository
            .findById(planId)
            .orElseThrow(() -> new ResourceNotFoundException("Plan", planId));
    if (request.features() != null) {
      for (Map.Entry<String, Boolean> entry : request.features().entrySet()) {
        if (entry.getValue() == null || !PlanFeatures.known(entry.getKey())) {
          throw new IllegalArgumentException("Fonctionnalité inconnue : " + entry.getKey());
        }
      }
    }
    int previousMonthly = plan.getPriceMonthly() == null ? 0 : plan.getPriceMonthly();
    int previousYearly = plan.getPriceYearly() == null ? 0 : plan.getPriceYearly();
    if (request.priceMonthly() != null) plan.setPriceMonthly(request.priceMonthly());
    if (request.priceYearly() != null) plan.setPriceYearly(request.priceYearly());
    if (request.maxUsers() != null) plan.setMaxUsers(request.maxUsers());
    if (request.maxStores() != null) plan.setMaxStores(request.maxStores());
    if (request.maxProducts() != null) plan.setMaxProducts(request.maxProducts());
    if (request.maxSalesPerMonth() != null) plan.setMaxSalesPerMonth(request.maxSalesPerMonth());
    if (request.maxClients() != null) plan.setMaxClients(request.maxClients());
    if (request.maxSuppliers() != null) plan.setMaxSuppliers(request.maxSuppliers());
    if (request.dataRetentionMonths() != null) {
      plan.setDataRetentionMonths(request.dataRetentionMonths());
    }
    if (request.active() != null) plan.setIsActive(request.active());
    if (request.features() != null) {
      for (Map.Entry<String, Boolean> entry : request.features().entrySet()) {
        PlanFeatures.apply(plan, entry.getKey(), entry.getValue());
      }
    }
    Plan saved = planRepository.save(plan);
    cachedLookups.evictPlans();
    auditLogService.log(
        null,
        principal.userId(),
        "PLAN_UPDATED",
        "Plan",
        saved.getId(),
        Map.of(
            "slug", saved.getSlug(),
            "previousPriceMonthly", previousMonthly,
            "priceMonthly", saved.getPriceMonthly(),
            "previousPriceYearly", previousYearly,
            "priceYearly", saved.getPriceYearly()),
        null);
    return toItem(saved);
  }

  private AdminPlanItem toItem(Plan plan) {
    long subscribed =
        subscriptionRepository.findAll().stream()
            .filter(sub -> plan.getId().equals(sub.getPlanId()) && sub.isActive())
            .count();
    return new AdminPlanItem(
        plan.getId(),
        plan.getSlug(),
        plan.getName(),
        plan.getPriceMonthly() == null ? 0 : plan.getPriceMonthly(),
        plan.getPriceYearly() == null ? 0 : plan.getPriceYearly(),
        plan.getMaxStores() == null ? 0 : plan.getMaxStores(),
        plan.getMaxUsers() == null ? 0 : plan.getMaxUsers(),
        Boolean.TRUE.equals(plan.getIsActive()),
        subscribed,
        PlanFeatures.enabledLabels(plan),
        plan.getMaxProducts() == null ? 0 : plan.getMaxProducts(),
        plan.getMaxSalesPerMonth() == null ? 0 : plan.getMaxSalesPerMonth(),
        plan.getMaxClients() == null ? 0 : plan.getMaxClients(),
        plan.getMaxSuppliers() == null ? 0 : plan.getMaxSuppliers(),
        plan.getDataRetentionMonths() == null ? 0 : plan.getDataRetentionMonths(),
        PlanFeatures.snapshot(plan));
  }

  private static void requirePlatformAdmin(UserPrincipal principal) {
    if (principal == null || !principal.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
