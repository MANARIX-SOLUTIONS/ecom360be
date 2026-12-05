package com.ecom360.tenant.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecom360.identity.application.service.AuthService;
import com.ecom360.identity.application.service.RolePermissionService;
import com.ecom360.identity.domain.model.Permission;
import com.ecom360.identity.domain.model.User;
import com.ecom360.identity.domain.repository.UserRepository;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.BusinessRuleException;
import com.ecom360.shared.infrastructure.cache.CachedLookups;
import com.ecom360.shared.infrastructure.mail.EmailService;
import com.ecom360.store.application.dto.StoreResponse;
import com.ecom360.store.domain.model.Store;
import com.ecom360.store.domain.repository.StoreRepository;
import com.ecom360.tenant.application.dto.BusinessUserResponse;
import com.ecom360.tenant.application.dto.InviteUserRequest;
import com.ecom360.tenant.domain.model.Business;
import com.ecom360.tenant.domain.model.BusinessRole;
import com.ecom360.tenant.domain.model.BusinessUser;
import com.ecom360.tenant.domain.model.BusinessUserStore;
import com.ecom360.tenant.domain.model.Plan;
import com.ecom360.tenant.domain.model.PlanFeatures;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.BusinessRoleRepository;
import com.ecom360.tenant.domain.repository.BusinessUserRepository;
import com.ecom360.tenant.domain.repository.BusinessUserStoreRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class BusinessUserServiceTest {

  @Mock private BusinessUserRepository businessUserRepository;
  @Mock private BusinessUserStoreRepository businessUserStoreRepository;
  @Mock private UserRepository userRepository;
  @Mock private BusinessRepository businessRepository;
  @Mock private StoreRepository storeRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private SubscriptionService subscriptionService;
  @Mock private AuthService authService;
  @Mock private EmailService emailService;
  @Mock private RolePermissionService permissionService;
  @Mock private BusinessRoleRepository businessRoleRepository;
  @Mock private CachedLookups cachedLookups;

  private BusinessUserService service;
  private UUID businessId;
  private UserPrincipal owner;
  private UserPrincipal manager;

  @BeforeEach
  void setUp() {
    businessId = UUID.randomUUID();
    owner =
        new UserPrincipal(
            UUID.randomUUID(),
            "owner@demo.local",
            businessId,
            "PROPRIETAIRE",
            UUID.randomUUID(),
            false);
    manager =
        new UserPrincipal(
            UUID.randomUUID(),
            "manager@demo.local",
            businessId,
            "GESTIONNAIRE",
            UUID.randomUUID(),
            false);
    service =
        new BusinessUserService(
            businessUserRepository,
            businessUserStoreRepository,
            userRepository,
            businessRepository,
            storeRepository,
            passwordEncoder,
            subscriptionService,
            authService,
            emailService,
            permissionService,
            businessRoleRepository,
            cachedLookups);
  }

  @Test
  void listSkipsMembershipWhenUserRowIsMissing() {
    BusinessRole role = BusinessRole.createSystem(businessId, "GESTIONNAIRE", "Gestionnaire", true);
    User user = User.create("Awa Diallo", "awa@demo.local", "hash", null);
    user.setId(UUID.randomUUID());
    BusinessUser member = BusinessUser.create(businessId, user.getId(), role);
    member.setId(UUID.randomUUID());
    BusinessUser orphan = BusinessUser.create(businessId, UUID.randomUUID(), role);
    orphan.setId(UUID.randomUUID());
    when(businessUserRepository.findByBusinessIdAndIsActive(businessId, true))
        .thenReturn(List.of(member, orphan));
    when(userRepository.findAllById(any())).thenReturn(List.of(user));

    List<BusinessUserResponse> result = service.list(owner);

    assertThat(result).extracting(BusinessUserResponse::userId).containsExactly(user.getId());
    verify(permissionService).require(owner, Permission.BUSINESS_USERS_READ);
  }

  @Test
  void listReturnsStoreNamesWhenRestricted() {
    BusinessRole role = BusinessRole.createSystem(businessId, "CAISSIER", "Caissier", true);
    User user = User.create("Awa Diallo", "awa@demo.local", "hash", null);
    user.setId(UUID.randomUUID());
    BusinessUser member = BusinessUser.create(businessId, user.getId(), role);
    member.setId(UUID.randomUUID());
    Store plateau = Store.create(businessId, "Plateau", null, null);
    plateau.setId(UUID.randomUUID());
    Store cocody = Store.create(businessId, "Cocody", null, null);
    cocody.setId(UUID.randomUUID());
    when(businessUserRepository.findByBusinessIdAndIsActive(businessId, true))
        .thenReturn(List.of(member));
    when(userRepository.findAllById(any())).thenReturn(List.of(user));
    when(businessUserStoreRepository.findByBusinessUserIdIn(any()))
        .thenReturn(
            List.of(
                BusinessUserStore.create(member.getId(), plateau.getId()),
                BusinessUserStore.create(member.getId(), cocody.getId())));
    when(storeRepository.findAllById(any())).thenReturn(List.of(plateau, cocody));

    List<BusinessUserResponse> result = service.list(owner);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).storeIds()).containsExactly(plateau.getId(), cocody.getId());
    assertThat(result.get(0).storeNames()).containsExactly("Plateau", "Cocody");
  }

  @Test
  void listReturnsEmptyStoresWhenUnrestricted() {
    BusinessRole role = BusinessRole.createSystem(businessId, "CAISSIER", "Caissier", true);
    User user = User.create("Awa Diallo", "awa@demo.local", "hash", null);
    user.setId(UUID.randomUUID());
    BusinessUser member = BusinessUser.create(businessId, user.getId(), role);
    member.setId(UUID.randomUUID());
    when(businessUserRepository.findByBusinessIdAndIsActive(businessId, true))
        .thenReturn(List.of(member));
    when(userRepository.findAllById(any())).thenReturn(List.of(user));
    when(businessUserStoreRepository.findByBusinessUserIdIn(any())).thenReturn(List.of());

    List<BusinessUserResponse> result = service.list(owner);

    assertThat(result.get(0).storeIds()).isEmpty();
    assertThat(result.get(0).storeNames()).isEmpty();
    verify(storeRepository, never()).findAllById(any());
  }

  @Test
  void listAssignableStoresReturnsActiveStoresOfTheBusiness() {
    Store plateau = Store.create(businessId, "Plateau", null, null);
    plateau.setId(UUID.randomUUID());
    when(storeRepository.findByBusinessIdAndIsActive(businessId, true))
        .thenReturn(List.of(plateau));

    List<StoreResponse> result = service.listAssignableStores(manager);

    assertThat(result).extracting(StoreResponse::name).containsExactly("Plateau");
    verify(permissionService).require(manager, Permission.BUSINESS_USERS_UPDATE);
  }

  @Test
  void ownerInvitesManagerWithinStarterLimit() {
    givenPlan(2);
    givenActiveMembers(1);
    User user = givenUser("awa@demo.local");
    givenRole("GESTIONNAIRE", "Gestionnaire");
    givenNoMembership(user);
    givenSaveAssignsId();

    BusinessUserResponse response =
        service.invite(new InviteUserRequest("awa@demo.local", "gestionnaire"), owner);

    assertThat(response.role()).isEqualTo("GESTIONNAIRE");
    assertThat(response.email()).isEqualTo("awa@demo.local");
    assertThat(response.isActive()).isTrue();
    verify(permissionService).require(owner, Permission.BUSINESS_USERS_CREATE);
    verify(businessUserRepository, times(1)).save(any(BusinessUser.class));
  }

  @Test
  void newInviteRepliesToBusinessEmail() {
    givenPlan(2);
    givenActiveMembers(1);
    givenRole("GESTIONNAIRE", "Gestionnaire");
    when(userRepository.findByEmail("awa@demo.local")).thenReturn(Optional.empty());
    when(passwordEncoder.encode(any())).thenReturn("hash");
    when(userRepository.save(any(User.class)))
        .thenAnswer(
            invocation -> {
              User saved = invocation.getArgument(0);
              saved.setId(UUID.randomUUID());
              return saved;
            });
    when(authService.createPasswordResetToken(any())).thenReturn("raw-token");
    when(emailService.buildResetPasswordLink("raw-token"))
        .thenReturn("http://localhost/reset-password?token=raw-token");
    when(businessRepository.findById(businessId))
        .thenReturn(Optional.of(Business.create("Manarix Ecom", "owner@manarix.sn")));
    when(businessUserRepository.findByBusinessIdAndUserId(eq(businessId), any()))
        .thenReturn(Optional.empty());
    givenSaveAssignsId();

    service.invite(new InviteUserRequest("awa@demo.local", "gestionnaire"), owner);

    verify(emailService)
        .sendInvitationEmail(
            eq("awa@demo.local"),
            eq("awa"),
            eq("Manarix Ecom"),
            eq("http://localhost/reset-password?token=raw-token"),
            eq("owner@manarix.sn"),
            eq("Manarix Ecom"));
  }

  @Test
  void existingUserInviteSendsInvitationAgain() {
    givenPlan(2);
    givenActiveMembers(1);
    User user = givenUser("awa@demo.local");
    givenRole("GESTIONNAIRE", "Gestionnaire");
    givenNoMembership(user);
    givenSaveAssignsId();
    when(authService.createPasswordResetToken(user.getId())).thenReturn("raw-token");
    when(emailService.buildResetPasswordLink("raw-token"))
        .thenReturn("http://localhost/reset-password?token=raw-token");
    when(businessRepository.findById(businessId))
        .thenReturn(Optional.of(Business.create("Manarix Ecom", "owner@manarix.sn")));

    service.invite(new InviteUserRequest("awa@demo.local", "gestionnaire"), owner);

    verify(userRepository, never()).save(any());
    verify(emailService)
        .sendInvitationEmail(
            eq("awa@demo.local"),
            eq("Awa Diallo"),
            eq("Manarix Ecom"),
            eq("http://localhost/reset-password?token=raw-token"),
            eq("owner@manarix.sn"),
            eq("Manarix Ecom"));
  }

  @Test
  void ownerInviteRefusedWhenStarterQuotaIsFull() {
    givenPlan(2);
    givenActiveMembers(2);

    assertThatThrownBy(
            () -> service.invite(new InviteUserRequest("awa@demo.local", "GESTIONNAIRE"), owner))
        .isInstanceOf(BusinessRuleException.class)
        .hasMessageContaining("Limite du plan");
    verify(businessUserRepository, never()).save(any());
  }

  @Test
  void ownerInvitesManagerWhenPlanUsersAreUnlimited() {
    givenPlan(0);
    lenient()
        .when(businessUserRepository.findByBusinessIdAndIsActive(businessId, true))
        .thenReturn(activeMembers(8));
    User user = givenUser("awa@demo.local");
    givenRole("GESTIONNAIRE", "Gestionnaire");
    givenNoMembership(user);
    givenSaveAssignsId();

    BusinessUserResponse response =
        service.invite(new InviteUserRequest("awa@demo.local", "manager"), owner);

    assertThat(response.role()).isEqualTo("GESTIONNAIRE");
    assertThat(response.isActive()).isTrue();
  }

  @Test
  void managerCannotInviteManager() {
    givenPlan(5);
    givenActiveMembers(1);

    assertThatThrownBy(
            () -> service.invite(new InviteUserRequest("awa@demo.local", "manager"), manager))
        .isInstanceOf(AccessDeniedException.class);
    verify(userRepository, never()).findByEmail(any());
  }

  @Test
  void cashierInviteStaysAllowedWithoutRoleManagement() {
    givenPlan(2);
    givenActiveMembers(1);
    lenient()
        .when(subscriptionService.isFeatureDenied(businessId, PlanFeatures.ROLE_MANAGEMENT))
        .thenReturn(true);
    User user = givenUser("kine@demo.local");
    givenRole("CAISSIER", "Caissier");
    givenNoMembership(user);
    givenSaveAssignsId();

    BusinessUserResponse response =
        service.invite(new InviteUserRequest("kine@demo.local", "caissier"), owner);

    assertThat(response.role()).isEqualTo("CAISSIER");
    assertThat(response.isActive()).isTrue();
  }

  @Test
  void ownerDeactivatesCashier() {
    BusinessRole role = BusinessRole.createSystem(businessId, "CAISSIER", "Caissier", true);
    BusinessUser member = BusinessUser.create(businessId, UUID.randomUUID(), role);
    member.setId(UUID.randomUUID());
    when(businessUserRepository.findByIdWithRole(member.getId())).thenReturn(Optional.of(member));

    service.deactivateManager(member.getId(), owner);

    assertThat(member.getIsActive()).isFalse();
    verify(permissionService).require(owner, Permission.BUSINESS_USERS_DELETE);
    verify(businessUserRepository).save(member);
  }

  @Test
  void ownerDeactivatesManager() {
    BusinessRole role = BusinessRole.createSystem(businessId, "GESTIONNAIRE", "Gestionnaire", true);
    BusinessUser member = BusinessUser.create(businessId, UUID.randomUUID(), role);
    member.setId(UUID.randomUUID());
    when(businessUserRepository.findByIdWithRole(member.getId())).thenReturn(Optional.of(member));

    service.deactivateManager(member.getId(), owner);

    assertThat(member.getIsActive()).isFalse();
    verify(permissionService).require(owner, Permission.BUSINESS_USERS_DELETE);
    verify(businessUserRepository).save(member);
  }

  @Test
  void ownerCannotDeactivateOwner() {
    BusinessRole role = BusinessRole.createSystem(businessId, "PROPRIETAIRE", "Propriétaire", true);
    BusinessUser member = BusinessUser.create(businessId, UUID.randomUUID(), role);
    member.setId(UUID.randomUUID());
    when(businessUserRepository.findByIdWithRole(member.getId())).thenReturn(Optional.of(member));

    assertThatThrownBy(() -> service.deactivateManager(member.getId(), owner))
        .isInstanceOf(BusinessRuleException.class);
    verify(businessUserRepository, never()).save(any());
  }

  @Test
  void reinviteInactiveManagerReactivatesSameMembership() {
    givenPlan(2);
    givenActiveMembers(1);
    User user = givenUser("awa@demo.local");
    BusinessRole role = givenRole("GESTIONNAIRE", "Gestionnaire");
    BusinessUser inactive = BusinessUser.create(businessId, user.getId(), role);
    inactive.setId(UUID.randomUUID());
    inactive.setIsActive(false);
    when(businessUserRepository.findByBusinessIdAndUserId(businessId, user.getId()))
        .thenReturn(Optional.of(inactive));
    when(businessUserRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    BusinessUserResponse response =
        service.invite(new InviteUserRequest("awa@demo.local", "gestionnaire"), owner);

    assertThat(response.id()).isEqualTo(inactive.getId());
    assertThat(response.isActive()).isTrue();
    assertThat(response.role()).isEqualTo("GESTIONNAIRE");
    verify(businessUserRepository, times(1)).save(inactive);
    verify(userRepository, never()).save(any());
  }

  private void givenPlan(int maxUsers) {
    Plan plan = new Plan();
    plan.setMaxUsers(maxUsers);
    plan.setFeatureRoleManagement(false);
    when(subscriptionService.getPlanForBusiness(businessId)).thenReturn(Optional.of(plan));
  }

  private void givenActiveMembers(int count) {
    when(businessUserRepository.findByBusinessIdAndIsActive(businessId, true))
        .thenReturn(activeMembers(count));
  }

  private List<BusinessUser> activeMembers(int count) {
    BusinessRole role = BusinessRole.createSystem(businessId, "PROPRIETAIRE", "Propriétaire", true);
    return IntStream.range(0, count)
        .mapToObj(
            ignored -> {
              BusinessUser member = BusinessUser.create(businessId, UUID.randomUUID(), role);
              member.setId(UUID.randomUUID());
              return member;
            })
        .toList();
  }

  private User givenUser(String email) {
    User user = User.create("Awa Diallo", email, "hash", null);
    user.setId(UUID.randomUUID());
    when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
    return user;
  }

  private BusinessRole givenRole(String code, String name) {
    BusinessRole role = BusinessRole.createSystem(businessId, code, name, true);
    role.setId(UUID.randomUUID());
    when(businessRoleRepository.findByBusinessIdAndCode(businessId, code))
        .thenReturn(Optional.of(role));
    return role;
  }

  private void givenNoMembership(User user) {
    when(businessUserRepository.findByBusinessIdAndUserId(businessId, user.getId()))
        .thenReturn(Optional.empty());
  }

  private void givenSaveAssignsId() {
    when(businessUserRepository.save(any(BusinessUser.class)))
        .thenAnswer(
            invocation -> {
              BusinessUser saved = invocation.getArgument(0);
              if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
              }
              return saved;
            });
  }
}
