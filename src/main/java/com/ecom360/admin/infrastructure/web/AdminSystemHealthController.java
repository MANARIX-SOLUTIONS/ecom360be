package com.ecom360.admin.infrastructure.web;

import com.ecom360.admin.application.dto.AdminSystemHealthResponse;
import com.ecom360.admin.application.service.AdminSystemHealthService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_BASE + "/admin/system")
@Tag(name = "Admin System", description = "Platform admin: operational health")
@SecurityRequirement(name = "bearerAuth")
public class AdminSystemHealthController {

  private final AdminSystemHealthService adminSystemHealthService;

  public AdminSystemHealthController(AdminSystemHealthService adminSystemHealthService) {
    this.adminSystemHealthService = adminSystemHealthService;
  }

  @GetMapping("/health")
  @Operation(summary = "Verified platform health checks")
  public ResponseEntity<AdminSystemHealthResponse> health(
      @AuthenticationPrincipal UserPrincipal p) {
    return ResponseEntity.ok(adminSystemHealthService.getHealth(p));
  }
}
