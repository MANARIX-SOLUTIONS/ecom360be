package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminFeatureFlagResponse;
import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.platform.domain.model.FeatureFlag;
import com.ecom360.platform.domain.repository.FeatureFlagRepository;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminFeatureFlagService {

  private final FeatureFlagRepository featureFlagRepository;
  private final AuditLogService auditLogService;

  public AdminFeatureFlagService(
      FeatureFlagRepository featureFlagRepository, AuditLogService auditLogService) {
    this.featureFlagRepository = featureFlagRepository;
    this.auditLogService = auditLogService;
  }

  public List<AdminFeatureFlagResponse> list(UserPrincipal p) {
    requirePlatformAdmin(p);
    return featureFlagRepository.findAllByOrderByKeyAsc().stream().map(this::map).toList();
  }

  @Transactional
  public AdminFeatureFlagResponse update(String key, boolean enabled, UserPrincipal p) {
    requirePlatformAdmin(p);
    FeatureFlag flag =
        featureFlagRepository
            .findByKey(key)
            .orElseThrow(() -> new ResourceNotFoundException("FeatureFlag", key));
    boolean previous = flag.isEnabled();
    if (enabled) {
      flag.enable();
    } else {
      flag.disable();
    }
    FeatureFlag saved = featureFlagRepository.save(flag);
    auditLogService.log(
        null,
        p.userId(),
        "FEATURE_FLAG_UPDATE",
        "FeatureFlag",
        saved.getId(),
        Map.of("key", key, "previous", previous, "enabled", enabled),
        null);
    return map(saved);
  }

  private AdminFeatureFlagResponse map(FeatureFlag flag) {
    return new AdminFeatureFlagResponse(
        flag.getId(),
        flag.getKey(),
        flag.getLabel(),
        flag.getDescription(),
        flag.isEnabled(),
        flag.getUpdatedAt());
  }

  private static void requirePlatformAdmin(UserPrincipal p) {
    if (p == null || !p.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
