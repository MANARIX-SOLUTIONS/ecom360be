package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminSearchResponse;
import com.ecom360.audit.domain.model.AuditLog;
import com.ecom360.audit.domain.repository.AuditLogRepository;
import com.ecom360.identity.domain.model.User;
import com.ecom360.identity.domain.repository.UserRepository;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.store.domain.model.Store;
import com.ecom360.store.domain.repository.StoreRepository;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.InvoiceRepository;
import com.ecom360.tenant.payment.domain.repository.SubscriptionPaymentIntentRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
public class AdminSearchService {

  private static final int LIMIT = 5;

  private final BusinessRepository businessRepository;
  private final UserRepository userRepository;
  private final InvoiceRepository invoiceRepository;
  private final SubscriptionPaymentIntentRepository paymentIntentRepository;
  private final AuditLogRepository auditLogRepository;
  private final StoreRepository storeRepository;

  public AdminSearchService(
      BusinessRepository businessRepository,
      UserRepository userRepository,
      InvoiceRepository invoiceRepository,
      SubscriptionPaymentIntentRepository paymentIntentRepository,
      AuditLogRepository auditLogRepository,
      StoreRepository storeRepository) {
    this.businessRepository = businessRepository;
    this.userRepository = userRepository;
    this.invoiceRepository = invoiceRepository;
    this.paymentIntentRepository = paymentIntentRepository;
    this.auditLogRepository = auditLogRepository;
    this.storeRepository = storeRepository;
  }

  public AdminSearchResponse search(UserPrincipal p, String query) {
    requirePlatformAdmin(p);
    String q = query == null ? "" : query.trim();
    if (q.length() < 2) {
      return new AdminSearchResponse(
          List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }
    var page = PageRequest.of(0, LIMIT);

    List<AdminSearchResponse.CompanyHit> companies =
        businessRepository.searchByNameOrOwner(q, null, null, page).getContent().stream()
            .map(
                b ->
                    new AdminSearchResponse.CompanyHit(
                        b.getId(), b.getName(), b.getEmail(), b.getStatus()))
            .toList();

    List<AdminSearchResponse.UserHit> users =
        userRepository.searchByNameEmailOrBusiness(q, null, null, page).getContent().stream()
            .map(
                u ->
                    new AdminSearchResponse.UserHit(
                        u.getId(), u.getFullName(), u.getEmail(), statusOf(u)))
            .toList();

    List<AdminSearchResponse.InvoiceHit> invoices =
        invoiceRepository.findByNumberContainingIgnoreCase(q, page).stream()
            .map(
                i ->
                    new AdminSearchResponse.InvoiceHit(
                        i.getId(),
                        i.getNumber(),
                        i.getBusinessId(),
                        i.getStatus(),
                        i.getAmount() != null ? i.getAmount() : 0))
            .toList();

    List<AdminSearchResponse.PaymentHit> payments =
        paymentIntentRepository.findByExternalRefContainingIgnoreCase(q, page).stream()
            .map(
                intent ->
                    new AdminSearchResponse.PaymentHit(
                        intent.getId(),
                        intent.getBusinessId(),
                        intent.getStatus(),
                        intent.getAmount() != null ? intent.getAmount() : 0,
                        intent.getExternalRef()))
            .toList();

    List<AdminSearchResponse.AuditHit> audit = new ArrayList<>();
    audit.addAll(
        auditLogRepository.findByRequestIdOrderByCreatedAtDesc(q, page).getContent().stream()
            .map(this::mapAudit)
            .toList());
    try {
      UUID id = UUID.fromString(q);
      auditLogRepository.findById(id).ifPresent(log -> audit.add(mapAudit(log)));
    } catch (IllegalArgumentException ignored) {
      // not a UUID
    }

    List<Store> storeRows = storeRepository.searchAll(q, null, page).getContent();
    Map<UUID, String> storeBusinessNames =
        businessRepository
            .findAllById(storeRows.stream().map(Store::getBusinessId).distinct().toList())
            .stream()
            .collect(Collectors.toMap(Business::getId, Business::getName));
    List<AdminSearchResponse.StoreHit> stores =
        storeRows.stream()
            .map(
                store ->
                    new AdminSearchResponse.StoreHit(
                        store.getId(),
                        store.getBusinessId(),
                        store.getName(),
                        storeBusinessNames.getOrDefault(store.getBusinessId(), "—"),
                        Boolean.TRUE.equals(store.getIsActive())))
            .toList();

    return new AdminSearchResponse(companies, users, invoices, payments, audit, stores);
  }

  private AdminSearchResponse.AuditHit mapAudit(AuditLog log) {
    return new AdminSearchResponse.AuditHit(
        log.getId(), log.getAction(), log.getEntityType(), log.getRequestId());
  }

  private static String statusOf(User user) {
    return Boolean.TRUE.equals(user.getIsActive()) ? "active" : "disabled";
  }

  private static void requirePlatformAdmin(UserPrincipal p) {
    if (p == null || !p.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
