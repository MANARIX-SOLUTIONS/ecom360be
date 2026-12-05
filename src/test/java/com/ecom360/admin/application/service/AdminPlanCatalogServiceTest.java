package com.ecom360.admin.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecom360.admin.application.dto.AdminUpdatePlanRequest;
import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.infrastructure.cache.CachedLookups;
import com.ecom360.tenant.domain.model.Plan;
import com.ecom360.tenant.domain.model.PlanFeatures;
import com.ecom360.tenant.domain.model.Subscription;
import com.ecom360.tenant.domain.repository.PlanRepository;
import com.ecom360.tenant.domain.repository.SubscriptionRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminPlanCatalogServiceTest {

  @Mock private PlanRepository planRepository;
  @Mock private SubscriptionRepository subscriptionRepository;
  @Mock private AuditLogService auditLogService;
  @Mock private CachedLookups cachedLookups;
  @Mock private Subscription subscription;

  private AdminPlanCatalogService service;
  private UserPrincipal admin;

  @BeforeEach
  void setUp() {
    service =
        new AdminPlanCatalogService(
            planRepository, subscriptionRepository, auditLogService, cachedLookups);
    admin =
        new UserPrincipal(
            UUID.randomUUID(), "admin@ecom360.test", null, "PLATFORM_ADMIN", null, true);
  }

  @Test
  void updateChangesPriceAndEvictsCatalog() {
    UUID planId = UUID.randomUUID();
    Plan plan = new Plan();
    plan.setId(planId);
    plan.setSlug("pro");
    plan.setName("Pro");
    plan.setPriceMonthly(15000);
    plan.setPriceYearly(150000);
    plan.setIsActive(true);
    when(planRepository.findById(planId)).thenReturn(Optional.of(plan));
    when(planRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(subscription.getPlanId()).thenReturn(planId);
    when(subscription.isActive()).thenReturn(true);
    when(subscriptionRepository.findAll()).thenReturn(List.of(subscription));

    var updated =
        service.update(
            planId,
            new AdminUpdatePlanRequest(
                20000,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                Map.of(PlanFeatures.REPORTS, true)),
            admin);

    assertThat(updated.priceMonthly()).isEqualTo(20000);
    assertThat(updated.priceYearly()).isEqualTo(150000);
    assertThat(updated.features().get(PlanFeatures.REPORTS)).isTrue();
    assertThat(updated.subscribedCompanies()).isEqualTo(1);
    verify(cachedLookups).evictPlans();
    verify(auditLogService)
        .log(
            any(),
            any(),
            org.mockito.ArgumentMatchers.eq("PLAN_UPDATED"),
            any(),
            any(),
            any(),
            any());
  }

  @Test
  void rejectsUnknownFeature() {
    UUID planId = UUID.randomUUID();
    Plan plan = new Plan();
    plan.setId(planId);
    plan.setSlug("starter");
    plan.setName("Starter");
    when(planRepository.findById(planId)).thenReturn(Optional.of(plan));

    assertThatThrownBy(
            () ->
                service.update(
                    planId,
                    new AdminUpdatePlanRequest(
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        Map.of("nope", true)),
                    admin))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsNonAdmin() {
    UserPrincipal merchant =
        new UserPrincipal(
            UUID.randomUUID(), "owner@test.com", UUID.randomUUID(), "PROPRIETAIRE", null, false);
    assertThatThrownBy(
            () ->
                service.update(
                    UUID.randomUUID(),
                    new AdminUpdatePlanRequest(
                        1, null, null, null, null, null, null, null, null, null, null),
                    merchant))
        .isInstanceOf(AccessDeniedException.class);
  }
}
