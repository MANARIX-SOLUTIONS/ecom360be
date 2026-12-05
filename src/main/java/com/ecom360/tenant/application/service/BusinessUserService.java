package com.ecom360.tenant.application.service;

import com.ecom360.identity.application.service.AuthService;
import com.ecom360.identity.application.service.RolePermissionService;
import com.ecom360.identity.domain.model.Permission;
import com.ecom360.identity.domain.model.User;
import com.ecom360.identity.domain.repository.UserRepository;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.BusinessRuleException;
import com.ecom360.shared.domain.exception.ResourceAlreadyExistsException;
import com.ecom360.shared.domain.exception.ResourceNotFoundException;
import com.ecom360.shared.infrastructure.cache.CachedLookups;
import com.ecom360.shared.infrastructure.mail.EmailService;
import com.ecom360.store.application.dto.StoreResponse;
import com.ecom360.store.domain.model.Store;
import com.ecom360.store.domain.repository.StoreRepository;
import com.ecom360.tenant.application.dto.AssignStoresRequest;
import com.ecom360.tenant.application.dto.BusinessUserResponse;
import com.ecom360.tenant.application.dto.InviteUserRequest;
import com.ecom360.tenant.application.util.RoleCodeNormalizer;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.model.BusinessRole;
import com.ecom360.tenant.domain.model.BusinessUser;
import com.ecom360.tenant.domain.model.BusinessUserStore;
import com.ecom360.tenant.domain.model.PlanFeatures;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.BusinessRoleRepository;
import com.ecom360.tenant.domain.repository.BusinessUserRepository;
import com.ecom360.tenant.domain.repository.BusinessUserStoreRepository;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessUserService {

  private static final Logger log = LoggerFactory.getLogger(BusinessUserService.class);
  private static final int TEMP_PASSWORD_LENGTH = 24;

  private final BusinessUserRepository businessUserRepository;
  private final BusinessUserStoreRepository businessUserStoreRepository;
  private final UserRepository userRepository;
  private final BusinessRepository businessRepository;
  private final StoreRepository storeRepository;
  private final PasswordEncoder passwordEncoder;
  private final SubscriptionService subscriptionService;
  private final AuthService authService;
  private final EmailService emailService;
  private final RolePermissionService permissionService;
  private final BusinessRoleRepository businessRoleRepository;
  private final CachedLookups cachedLookups;

  public BusinessUserService(
      BusinessUserRepository businessUserRepository,
      BusinessUserStoreRepository businessUserStoreRepository,
      UserRepository userRepository,
      BusinessRepository businessRepository,
      StoreRepository storeRepository,
      PasswordEncoder passwordEncoder,
      SubscriptionService subscriptionService,
      AuthService authService,
      EmailService emailService,
      RolePermissionService permissionService,
      BusinessRoleRepository businessRoleRepository,
      CachedLookups cachedLookups) {
    this.businessUserRepository = businessUserRepository;
    this.businessUserStoreRepository = businessUserStoreRepository;
    this.userRepository = userRepository;
    this.businessRepository = businessRepository;
    this.storeRepository = storeRepository;
    this.passwordEncoder = passwordEncoder;
    this.subscriptionService = subscriptionService;
    this.authService = authService;
    this.emailService = emailService;
    this.permissionService = permissionService;
    this.businessRoleRepository = businessRoleRepository;
    this.cachedLookups = cachedLookups;
  }

  public List<BusinessUserResponse> list(UserPrincipal p) {
    requireBiz(p);
    permissionService.require(p, Permission.BUSINESS_USERS_READ);
    List<BusinessUser> members =
        businessUserRepository.findByBusinessIdAndIsActive(p.businessId(), true);
    if (members.isEmpty()) {
      return List.of();
    }
    Map<UUID, User> usersById =
        userRepository.findAllById(members.stream().map(BusinessUser::getUserId).toList()).stream()
            .collect(Collectors.toMap(User::getId, Function.identity()));
    List<UUID> memberIds = members.stream().map(BusinessUser::getId).toList();
    Map<UUID, List<BusinessUserStore>> linksByMember =
        businessUserStoreRepository.findByBusinessUserIdIn(memberIds).stream()
            .collect(Collectors.groupingBy(BusinessUserStore::getBusinessUserId));
    Set<UUID> assignedStoreIds =
        linksByMember.values().stream()
            .flatMap(List::stream)
            .map(BusinessUserStore::getStoreId)
            .collect(Collectors.toSet());
    Map<UUID, Store> storesById =
        assignedStoreIds.isEmpty()
            ? Map.of()
            : storeRepository.findAllById(assignedStoreIds).stream()
                .filter(store -> store.belongsTo(p.businessId()))
                .collect(Collectors.toMap(Store::getId, Function.identity()));
    List<BusinessUserResponse> responses =
        members.stream()
            .filter(member -> usersById.containsKey(member.getUserId()))
            .map(
                member ->
                    toResponse(
                        member,
                        usersById.get(member.getUserId()),
                        storeAssignments(
                            linksByMember.getOrDefault(member.getId(), List.of()), storesById)))
            .toList();
    int missing = members.size() - responses.size();
    if (missing > 0) {
      log.warn(
          "Skipped {} team membership(s) whose user row is missing for business {}",
          missing,
          p.businessId());
    }
    return responses;
  }

  @Transactional
  public BusinessUserResponse invite(InviteUserRequest req, UserPrincipal p) {
    requireBiz(p);
    permissionService.require(p, Permission.BUSINESS_USERS_CREATE);
    String roleCode = RoleCodeNormalizer.toBusinessRoleCode(req.role());
    assertWithinUserQuota(p.businessId());
    assertRoleAllowed(roleCode, p);

    User user = findOrCreateInvitedUser(req, p);
    BusinessRole role = requireRole(p.businessId(), roleCode);
    Optional<BusinessUser> existing =
        businessUserRepository.findByBusinessIdAndUserId(p.businessId(), user.getId());
    if (existing.isPresent()) {
      BusinessUser current = existing.get();
      if (current.isActive()) {
        throw new ResourceAlreadyExistsException("User", req.email() + " is already a member");
      }
      current.setIsActive(true);
      current.setBusinessRole(role);
      return toResponse(businessUserRepository.save(current), user, List.of(), List.of());
    }
    BusinessUser created = BusinessUser.create(p.businessId(), user.getId(), role);
    return toResponse(businessUserRepository.save(created), user, List.of(), List.of());
  }

  /** Toutes les boutiques actives, sans le filtre du compte connecté. */
  public List<StoreResponse> listAssignableStores(UserPrincipal p) {
    requireBiz(p);
    permissionService.require(p, Permission.BUSINESS_USERS_UPDATE);
    return storeRepository.findByBusinessIdAndIsActive(p.businessId(), true).stream()
        .map(BusinessUserService::toStoreResponse)
        .toList();
  }

  @Transactional
  public void deactivateManager(UUID businessUserId, UserPrincipal p) {
    requireBiz(p);
    permissionService.require(p, Permission.BUSINESS_USERS_DELETE);
    requireOwner(p);
    BusinessUser member =
        businessUserRepository
            .findByIdWithRole(businessUserId)
            .filter(bu -> bu.getBusinessId().equals(p.businessId()))
            .orElseThrow(() -> new ResourceNotFoundException("BusinessUser", businessUserId));
    if ("PROPRIETAIRE".equals(member.getBusinessRole().getCode())) {
      throw new BusinessRuleException("Le propriétaire ne peut pas être retiré de l'équipe.");
    }
    member.setIsActive(false);
    businessUserRepository.save(member);
  }

  @Transactional
  public List<StoreResponse> assignStores(
      UUID businessUserId, AssignStoresRequest req, UserPrincipal p) {
    requireBiz(p);
    permissionService.require(p, Permission.BUSINESS_USERS_UPDATE);
    BusinessUser bu =
        businessUserRepository
            .findByIdWithRole(businessUserId)
            .filter(b -> b.getBusinessId().equals(p.businessId()))
            .orElseThrow(() -> new ResourceNotFoundException("BusinessUser", businessUserId));
    businessUserStoreRepository.deleteByBusinessUserId(bu.getId());
    if (!req.storeIds().isEmpty()) {
      for (UUID storeId : req.storeIds()) {
        Store store =
            storeRepository
                .findById(storeId)
                .filter(s -> s.belongsTo(p.businessId()))
                .orElseThrow(() -> new ResourceNotFoundException("Store", storeId));
        businessUserStoreRepository.save(BusinessUserStore.create(bu.getId(), store.getId()));
      }
    }
    cachedLookups.evictAllStores();
    return getAssignedStores(businessUserId, p);
  }

  public List<StoreResponse> getAssignedStores(UUID businessUserId, UserPrincipal p) {
    requireBiz(p);
    permissionService.require(p, Permission.BUSINESS_USERS_READ);
    BusinessUser bu =
        businessUserRepository
            .findByIdWithRole(businessUserId)
            .filter(b -> b.getBusinessId().equals(p.businessId()))
            .orElseThrow(() -> new ResourceNotFoundException("BusinessUser", businessUserId));
    return businessUserStoreRepository.findByBusinessUserId(bu.getId()).stream()
        .map(BusinessUserStore::getStoreId)
        .map(id -> storeRepository.findById(id).orElse(null))
        .filter(s -> s != null && s.belongsTo(p.businessId()))
        .map(BusinessUserService::toStoreResponse)
        .toList();
  }

  private static StoreAssignment storeAssignments(
      List<BusinessUserStore> links, Map<UUID, Store> storesById) {
    List<UUID> storeIds = new ArrayList<>();
    List<String> storeNames = new ArrayList<>();
    for (BusinessUserStore link : links) {
      Store store = storesById.get(link.getStoreId());
      if (store == null) {
        continue;
      }
      storeIds.add(store.getId());
      storeNames.add(store.getName());
    }
    return new StoreAssignment(storeIds, storeNames);
  }

  private static StoreResponse toStoreResponse(Store store) {
    return new StoreResponse(
        store.getId(),
        store.getBusinessId(),
        store.getName(),
        store.getAddress(),
        store.getPhone(),
        store.getIsActive(),
        store.getCreatedAt(),
        store.getUpdatedAt());
  }

  private void assertWithinUserQuota(UUID businessId) {
    subscriptionService
        .getPlanForBusiness(businessId)
        .ifPresent(
            plan -> {
              if (!plan.isUnlimited(plan.getMaxUsers())) {
                long count =
                    businessUserRepository.findByBusinessIdAndIsActive(businessId, true).size();
                if (count >= plan.getMaxUsers()) {
                  throw new BusinessRuleException(
                      "Limite du plan atteinte : maximum "
                          + plan.getMaxUsers()
                          + " utilisateur(s). Passez à un plan supérieur.");
                }
              }
            });
  }

  private void assertRoleAllowed(String roleCode, UserPrincipal p) {
    if ("GESTIONNAIRE".equals(roleCode)) {
      requireOwner(p);
      return;
    }
    if ("CAISSIER".equals(roleCode)) {
      return;
    }
    if (subscriptionService.isFeatureDenied(p.businessId(), PlanFeatures.ROLE_MANAGEMENT)) {
      throw new BusinessRuleException(
          "Sur votre plan, seuls les comptes Caissier et Gestionnaire peuvent être invités. "
              + "Passez au plan Business pour les autres rôles.");
    }
  }

  private void requireOwner(UserPrincipal p) {
    if (!"PROPRIETAIRE".equals(RoleCodeNormalizer.toBusinessRoleCode(p.role()))) {
      throw new AccessDeniedException("Seul le propriétaire peut gérer les gestionnaires.");
    }
  }

  private BusinessRole requireRole(UUID businessId, String roleCode) {
    return businessRoleRepository
        .findByBusinessIdAndCode(businessId, roleCode)
        .orElseThrow(
            () -> new BusinessRuleException("Rôle inconnu pour cette entreprise: " + roleCode));
  }

  private User findOrCreateInvitedUser(InviteUserRequest req, UserPrincipal p) {
    User user = userRepository.findByEmail(req.email()).orElse(null);
    if (user == null) {
      String tempPassword = generateTempPassword();
      String tempName = req.email().contains("@") ? req.email().split("@")[0] : "Invité";
      user = User.create(tempName, req.email(), passwordEncoder.encode(tempPassword), null);
      user = userRepository.save(user);
    }
    sendInvitation(user, p);
    return user;
  }

  private void sendInvitation(User user, UserPrincipal p) {
    String rawToken = authService.createPasswordResetToken(user.getId());
    String setPasswordLink = emailService.buildResetPasswordLink(rawToken);
    Business business = businessRepository.findById(p.businessId()).orElse(null);
    String businessName = business != null ? business.getName() : "l'entreprise";
    String businessEmail = business != null ? business.getEmail() : null;
    emailService.sendInvitationEmail(
        user.getEmail(),
        user.getFullName(),
        businessName,
        setPasswordLink,
        businessEmail,
        businessName);
  }

  private static BusinessUserResponse toResponse(
      BusinessUser bu, User user, List<UUID> storeIds, List<String> storeNames) {
    return new BusinessUserResponse(
        bu.getId(),
        bu.getUserId(),
        user.getFullName(),
        user.getEmail(),
        bu.getBusinessRole().getCode(),
        bu.getBusinessRole().getName(),
        bu.getIsActive(),
        storeIds,
        storeNames);
  }

  private static BusinessUserResponse toResponse(
      BusinessUser bu, User user, StoreAssignment stores) {
    return toResponse(bu, user, stores.storeIds(), stores.storeNames());
  }

  private record StoreAssignment(List<UUID> storeIds, List<String> storeNames) {}

  private void requireBiz(UserPrincipal p) {
    if (!p.hasBusinessAccess()) {
      throw new AccessDeniedException("Business context required");
    }
  }

  private static String generateTempPassword() {
    SecureRandom random = new SecureRandom();
    byte[] bytes = new byte[TEMP_PASSWORD_LENGTH];
    random.nextBytes(bytes);
    return Base64.getEncoder()
        .encodeToString(bytes)
        .replaceAll("[^A-Za-z0-9]", "")
        .substring(0, TEMP_PASSWORD_LENGTH);
  }
}
