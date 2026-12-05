package com.ecom360.admin.infrastructure.web;

import com.ecom360.admin.application.dto.AdminFeatureFlagResponse;
import com.ecom360.admin.application.dto.AdminFeatureFlagUpdateRequest;
import com.ecom360.admin.application.service.AdminFeatureFlagService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_BASE + "/admin/system/features")
@Tag(name = "Admin Feature Flags", description = "Platform admin: persisted feature flags")
@SecurityRequirement(name = "bearerAuth")
public class AdminFeatureFlagController {

  private final AdminFeatureFlagService adminFeatureFlagService;

  public AdminFeatureFlagController(AdminFeatureFlagService adminFeatureFlagService) {
    this.adminFeatureFlagService = adminFeatureFlagService;
  }

  @GetMapping
  @Operation(summary = "List feature flags")
  public ResponseEntity<List<AdminFeatureFlagResponse>> list(
      @AuthenticationPrincipal UserPrincipal p) {
    return ResponseEntity.ok(adminFeatureFlagService.list(p));
  }

  @PatchMapping("/{key}")
  @Operation(summary = "Enable or disable a feature flag")
  public ResponseEntity<AdminFeatureFlagResponse> update(
      @PathVariable String key,
      @Valid @RequestBody AdminFeatureFlagUpdateRequest request,
      @AuthenticationPrincipal UserPrincipal p) {
    return ResponseEntity.ok(adminFeatureFlagService.update(key, request.enabled(), p));
  }
}
