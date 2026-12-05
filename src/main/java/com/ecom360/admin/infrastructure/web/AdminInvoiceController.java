package com.ecom360.admin.infrastructure.web;

import com.ecom360.admin.application.dto.AdminInvoiceResponse;
import com.ecom360.admin.application.service.AdminInvoiceService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.application.dto.PageResponse;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_BASE + "/admin/invoices")
@Tag(name = "Admin Invoices", description = "Platform admin: subscription invoices")
@SecurityRequirement(name = "bearerAuth")
public class AdminInvoiceController {

  private final AdminInvoiceService adminInvoiceService;

  public AdminInvoiceController(AdminInvoiceService adminInvoiceService) {
    this.adminInvoiceService = adminInvoiceService;
  }

  @GetMapping
  @Operation(summary = "List subscription invoices")
  public ResponseEntity<PageResponse<AdminInvoiceResponse>> list(
      @AuthenticationPrincipal UserPrincipal p,
      @RequestParam(required = false) UUID businessId,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(
        PageResponse.of(
            adminInvoiceService.list(
                p,
                businessId,
                status,
                from,
                to,
                search,
                PageRequest.of(page, Math.min(size, ApiConstants.MAX_PAGE_SIZE)))));
  }
}
