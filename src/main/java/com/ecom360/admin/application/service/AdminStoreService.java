package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminStoreListItem;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.BusinessRuleException;
import com.ecom360.shared.domain.exception.ResourceNotFoundException;
import com.ecom360.shared.infrastructure.cache.CachedLookups;
import com.ecom360.store.application.dto.StoreRequest;
import com.ecom360.store.application.dto.StoreResponse;
import com.ecom360.store.domain.model.Store;
import com.ecom360.store.domain.repository.StoreRepository;
import com.ecom360.tenant.application.service.SubscriptionService;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminStoreService {

  private final BusinessRepository businessRepository;
  private final StoreRepository storeRepository;
  private final SubscriptionService subscriptionService;
  private final CachedLookups cachedLookups;

  public AdminStoreService(
      BusinessRepository businessRepository,
      StoreRepository storeRepository,
      SubscriptionService subscriptionService,
      CachedLookups cachedLookups) {
    this.businessRepository = businessRepository;
    this.storeRepository = storeRepository;
    this.subscriptionService = subscriptionService;
    this.cachedLookups = cachedLookups;
  }

  public Page<AdminStoreListItem> listAll(
      UserPrincipal p, String search, Boolean active, Pageable pageable) {
    requirePlatformAdmin(p);
    String q = search == null || search.isBlank() ? null : search.trim();
    Page<Store> page = storeRepository.searchAll(q, active, pageable);
    Map<UUID, String> names =
        businessRepository
            .findAllById(page.getContent().stream().map(Store::getBusinessId).distinct().toList())
            .stream()
            .collect(Collectors.toMap(Business::getId, Business::getName));
    return page.map(
        store ->
            new AdminStoreListItem(
                store.getId(),
                store.getBusinessId(),
                names.getOrDefault(store.getBusinessId(), "—"),
                store.getName(),
                store.getAddress(),
                store.getPhone(),
                Boolean.TRUE.equals(store.getIsActive()),
                store.getCreatedAt()));
  }

  public List<StoreResponse> list(UUID businessId, UserPrincipal p) {
    requirePlatformAdmin(p);
    businessRepository
        .findById(businessId)
        .orElseThrow(() -> new ResourceNotFoundException("Business", businessId));
    return storeRepository.findByBusinessId(businessId).stream().map(this::map).toList();
  }

  @Transactional
  public StoreResponse create(UUID businessId, StoreRequest req, UserPrincipal p) {
    requirePlatformAdmin(p);
    businessRepository
        .findById(businessId)
        .orElseThrow(() -> new ResourceNotFoundException("Business", businessId));
    subscriptionService.assertCanAddStore(
        businessId, storeRepository.findByBusinessIdAndIsActive(businessId, true).size());
    Store s = Store.create(businessId, req.name(), req.address(), req.phone());
    StoreResponse created = map(storeRepository.save(s));
    cachedLookups.evictAllStores();
    return created;
  }

  @Transactional
  public StoreResponse update(UUID businessId, UUID storeId, StoreRequest req, UserPrincipal p) {
    requirePlatformAdmin(p);
    businessRepository
        .findById(businessId)
        .orElseThrow(() -> new ResourceNotFoundException("Business", businessId));
    Store s = findStore(businessId, storeId);
    s.setName(req.name());
    s.setAddress(req.address());
    s.setPhone(req.phone());
    s.setIsActive(req.isActive());
    StoreResponse updated = map(storeRepository.save(s));
    cachedLookups.evictAllStores();
    return updated;
  }

  @Transactional
  public void delete(UUID businessId, UUID storeId, UserPrincipal p) {
    requirePlatformAdmin(p);
    businessRepository
        .findById(businessId)
        .orElseThrow(() -> new ResourceNotFoundException("Business", businessId));
    Store s = findStore(businessId, storeId);
    long active = storeRepository.findByBusinessIdAndIsActive(businessId, true).size();
    if (Boolean.TRUE.equals(s.getIsActive()) && active <= 1) {
      throw new BusinessRuleException("Impossible de supprimer le dernier magasin actif.");
    }
    s.deactivate();
    storeRepository.save(s);
    cachedLookups.evictAllStores();
  }

  private Store findStore(UUID businessId, UUID storeId) {
    return storeRepository
        .findById(storeId)
        .filter(s -> s.belongsTo(businessId))
        .orElseThrow(() -> new ResourceNotFoundException("Store", storeId));
  }

  private static void requirePlatformAdmin(UserPrincipal p) {
    if (p == null || !p.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }

  private StoreResponse map(Store s) {
    return new StoreResponse(
        s.getId(),
        s.getBusinessId(),
        s.getName(),
        s.getAddress(),
        s.getPhone(),
        s.getIsActive(),
        s.getCreatedAt(),
        s.getUpdatedAt());
  }
}
