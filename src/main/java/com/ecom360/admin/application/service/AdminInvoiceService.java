package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminInvoiceResponse;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.model.Invoice;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.InvoiceRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
public class AdminInvoiceService {

  private final InvoiceRepository invoiceRepository;
  private final BusinessRepository businessRepository;

  public AdminInvoiceService(
      InvoiceRepository invoiceRepository, BusinessRepository businessRepository) {
    this.invoiceRepository = invoiceRepository;
    this.businessRepository = businessRepository;
  }

  public Page<AdminInvoiceResponse> list(
      UserPrincipal p,
      UUID businessId,
      String status,
      Instant from,
      Instant to,
      String search,
      Pageable pageable) {
    requirePlatformAdmin(p);
    String normalizedStatus = blankToNull(status);
    String normalizedSearch = blankToNull(search);
    Page<Invoice> page =
        invoiceRepository.searchForAdmin(
            businessId, normalizedStatus, from, to, normalizedSearch, pageable);
    Map<UUID, String> names =
        businessRepository
            .findAllById(page.getContent().stream().map(Invoice::getBusinessId).distinct().toList())
            .stream()
            .collect(Collectors.toMap(Business::getId, Business::getName));
    return page.map(invoice -> map(invoice, names.getOrDefault(invoice.getBusinessId(), "—")));
  }

  private static AdminInvoiceResponse map(Invoice invoice, String businessName) {
    return new AdminInvoiceResponse(
        invoice.getId(),
        invoice.getNumber(),
        invoice.getBusinessId(),
        businessName,
        invoice.getSubscriptionId(),
        invoice.getAmount() != null ? invoice.getAmount() : 0,
        "XOF",
        invoice.getStatus(),
        invoice.getPaymentMethod(),
        invoice.getProvider(),
        invoice.getExternalRef(),
        invoice.getPaymentIntentId(),
        invoice.getDueDate(),
        invoice.getPaidAt(),
        invoice.getCreatedAt());
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private static void requirePlatformAdmin(UserPrincipal p) {
    if (p == null || !p.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
