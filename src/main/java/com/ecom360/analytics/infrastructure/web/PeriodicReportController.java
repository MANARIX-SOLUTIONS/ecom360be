package com.ecom360.analytics.infrastructure.web;

import com.ecom360.analytics.application.dto.PeriodicReportResponse;
import com.ecom360.analytics.application.service.PeriodicReportService;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.infrastructure.web.ApiConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_BASE + "/reports")
@Tag(name = "Rapports")
@SecurityRequirement(name = "bearerAuth")
public class PeriodicReportController {

  private final PeriodicReportService service;

  public PeriodicReportController(PeriodicReportService service) {
    this.service = service;
  }

  @GetMapping("/activity")
  @Operation(summary = "Rapport d'activité trimestriel, annuel ou mensuel", description = "Synthèse présentable : KPIs contre la période comparable, série mensuelle,"
      + " et, pour granularity=month, le détail jour par jour d'un mois de l'année."
      + " Paiements, dépenses par catégorie, top produits et marge si le plan le permet.")
  public ResponseEntity<PeriodicReportResponse> activity(
      @RequestParam String granularity,
      @RequestParam int year,
      @RequestParam(required = false) Integer quarter,
      @RequestParam(required = false) Integer month,
      @RequestParam(required = false) UUID storeId,
      @AuthenticationPrincipal UserPrincipal principal) {
    return ResponseEntity.ok(
        service.activity(principal, granularity, year, quarter, month, storeId));
  }
}
