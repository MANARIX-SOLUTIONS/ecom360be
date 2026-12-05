package com.ecom360.admin.infrastructure.web;

import com.ecom360.admin.application.dto.AdminSearchResponse;
import com.ecom360.admin.application.service.AdminSearchService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_BASE + "/admin/search")
@Tag(name = "Admin Search", description = "Platform admin: global search")
@SecurityRequirement(name = "bearerAuth")
public class AdminSearchController {

  private final AdminSearchService adminSearchService;

  public AdminSearchController(AdminSearchService adminSearchService) {
    this.adminSearchService = adminSearchService;
  }

  @GetMapping
  @Operation(summary = "Search companies, users, stores, invoices, payments and audit identifiers")
  public ResponseEntity<AdminSearchResponse> search(
      @AuthenticationPrincipal UserPrincipal p, @RequestParam(required = false) String q) {
    return ResponseEntity.ok(adminSearchService.search(p, q));
  }
}
