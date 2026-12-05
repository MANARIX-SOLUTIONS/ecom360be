package com.ecom360.admin.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.ResourceNotFoundException;
import com.ecom360.tenant.application.service.SubscriptionService;
import com.ecom360.tenant.domain.model.BusinessFeatureOverride;
import com.ecom360.tenant.domain.model.PlanFeatures;
import com.ecom360.tenant.domain.repository.BusinessFeatureOverrideRepository;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import java.util.HashMap;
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
class AdminBusinessFeatureServiceTest {

  @Mock private BusinessRepository businessRepository;
  @Mock private BusinessFeatureOverrideRepository overrideRepository;
  @Mock private SubscriptionService subscriptionService;
  @Mock private AuditLogService auditLogService;

  private AdminBusinessFeatureService service;
  private UserPrincipal admin;

  @BeforeEach
  void setUp() {
    service =
        new AdminBusinessFeatureService(
            businessRepository, overrideRepository, subscriptionService, auditLogService);
    admin =
        new UserPrincipal(
            UUID.randomUUID(), "admin@ecom360.test", null, "PLATFORM_ADMIN", null, true);
  }

  @Test
  void replaceStoresOverrideAndReportsEffectiveValue() {
    UUID businessId = UUID.randomUUID();
    when(businessRepository.existsById(businessId)).thenReturn(true);
    when(subscriptionService.getPlanForBusiness(businessId)).thenReturn(Optional.empty());
    BusinessFeatureOverride stored = new BusinessFeatureOverride();
    stored.setBusinessId(businessId);
    stored.setFeatureKey(PlanFeatures.API);
    stored.setEnabled(true);
    when(overrideRepository.findByBusinessId(businessId)).thenReturn(List.of(stored));
    when(overrideRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    Map<String, Boolean> overrides = new HashMap<>();
    overrides.put(PlanFeatures.API, true);
    overrides.put(PlanFeatures.REPORTS, null);
    var rows = service.replace(businessId, overrides, admin);

    verify(overrideRepository).deleteByBusinessId(businessId);
    var api =
        rows.stream().filter(row -> PlanFeatures.API.equals(row.key())).findFirst().orElseThrow();
    assertThat(api.override()).isTrue();
    assertThat(api.effective()).isTrue();
    assertThat(api.planEnabled()).isFalse();
    verify(auditLogService)
        .log(
            any(),
            any(),
            org.mockito.ArgumentMatchers.eq("BUSINESS_FEATURES_UPDATED"),
            any(),
            any(),
            any(),
            any());
  }

  @Test
  void rejectsUnknownKey() {
    UUID businessId = UUID.randomUUID();
    when(businessRepository.existsById(businessId)).thenReturn(true);
    assertThatThrownBy(() -> service.replace(businessId, Map.of("nope", true), admin))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void missingBusiness() {
    UUID businessId = UUID.randomUUID();
    when(businessRepository.existsById(businessId)).thenReturn(false);
    assertThatThrownBy(() -> service.list(businessId, admin))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void rejectsNonAdmin() {
    UserPrincipal merchant =
        new UserPrincipal(
            UUID.randomUUID(), "owner@test.com", UUID.randomUUID(), "PROPRIETAIRE", null, false);
    assertThatThrownBy(() -> service.list(UUID.randomUUID(), merchant))
        .isInstanceOf(AccessDeniedException.class);
  }
}
