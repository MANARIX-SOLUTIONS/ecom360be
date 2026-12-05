package com.ecom360.admin.application.dto;

import java.util.List;
import java.util.UUID;

public record AdminSearchResponse(
    List<CompanyHit> companies,
    List<UserHit> users,
    List<InvoiceHit> invoices,
    List<PaymentHit> payments,
    List<AuditHit> audit,
    List<StoreHit> stores) {

  public record CompanyHit(UUID id, String name, String email, String status) {}

  public record UserHit(UUID id, String name, String email, String status) {}

  public record InvoiceHit(UUID id, String number, UUID businessId, String status, int amount) {}

  public record PaymentHit(
      UUID intentId, UUID businessId, String status, int amount, String externalRef) {}

  public record AuditHit(UUID id, String action, String entityType, String requestId) {}

  public record StoreHit(
      UUID id, UUID businessId, String name, String businessName, boolean active) {}
}
