package com.ecom360.admin.infrastructure.web;

import com.ecom360.admin.application.dto.AdminStoreListItem;
import com.ecom360.admin.application.service.AdminStoreService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.application.dto.PageResponse;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_BASE + "/admin/stores")
@Tag(name = "Admin Stores", description = "Platform admin: all shops")
@SecurityRequirement(name = "bearerAuth")
public class AdminPlatformStoreController {

  private final AdminStoreService adminStoreService;

  public AdminPlatformStoreController(AdminStoreService adminStoreService) {
    this.adminStoreService = adminStoreService;
  }

  @GetMapping
  @Operation(summary = "List shops across all companies")
  public ResponseEntity<PageResponse<AdminStoreListItem>> list(
      @AuthenticationPrincipal UserPrincipal p,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) Boolean active,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(
        PageResponse.of(
            adminStoreService.listAll(
                p,
                search,
                active,
                PageRequest.of(page, Math.min(size, ApiConstants.MAX_PAGE_SIZE)))));
  }
}
