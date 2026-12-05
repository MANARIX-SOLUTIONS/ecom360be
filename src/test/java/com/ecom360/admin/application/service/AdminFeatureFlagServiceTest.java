package com.ecom360.admin.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.platform.domain.model.FeatureFlag;
import com.ecom360.platform.domain.repository.FeatureFlagRepository;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminFeatureFlagServiceTest {

  @Mock private FeatureFlagRepository featureFlagRepository;
  @Mock private AuditLogService auditLogService;

  private AdminFeatureFlagService service;
  private UserPrincipal admin;

  @BeforeEach
  void setUp() {
    service = new AdminFeatureFlagService(featureFlagRepository, auditLogService);
    admin =
        new UserPrincipal(
            UUID.randomUUID(), "admin@ecom360.test", null, "PLATFORM_ADMIN", null, true);
  }

  @Test
  void updatePersistsAndAudits() {
    FeatureFlag flag = new FeatureFlag();
    flag.setId(UUID.randomUUID());
    flag.setKey("public_api");
    flag.setLabel("API publique");
    flag.setIsEnabled(false);
    when(featureFlagRepository.findByKey("public_api")).thenReturn(Optional.of(flag));
    when(featureFlagRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    var response = service.update("public_api", true, admin);

    assertThat(response.enabled()).isTrue();
    verify(auditLogService)
        .log(
            any(),
            any(),
            org.mockito.ArgumentMatchers.eq("FEATURE_FLAG_UPDATE"),
            any(),
            any(),
            any(),
            any());
  }

  @Test
  void rejectsNonAdmin() {
    UserPrincipal merchant =
        new UserPrincipal(
            UUID.randomUUID(), "owner@test.com", UUID.randomUUID(), "PROPRIETAIRE", null, false);
    assertThatThrownBy(() -> service.list(merchant)).isInstanceOf(AccessDeniedException.class);
  }
}
