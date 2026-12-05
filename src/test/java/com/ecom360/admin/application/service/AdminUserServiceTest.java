package com.ecom360.admin.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecom360.audit.application.service.AuditLogService;
import com.ecom360.identity.application.service.AuthService;
import com.ecom360.identity.domain.model.User;
import com.ecom360.identity.domain.repository.UserRepository;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import com.ecom360.shared.domain.exception.BusinessRuleException;
import com.ecom360.shared.infrastructure.mail.EmailService;
import com.ecom360.tenant.domain.repository.BusinessRepository;
import com.ecom360.tenant.domain.repository.BusinessRoleRepository;
import com.ecom360.tenant.domain.repository.BusinessUserRepository;
import com.ecom360.tenant.domain.repository.PlanRepository;
import com.ecom360.tenant.domain.repository.SubscriptionRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

  @Mock private UserRepository userRepository;
  @Mock private BusinessUserRepository businessUserRepository;
  @Mock private BusinessRepository businessRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private SubscriptionRepository subscriptionRepository;
  @Mock private PlanRepository planRepository;
  @Mock private BusinessRoleRepository businessRoleRepository;
  @Mock private AuthService authService;
  @Mock private EmailService emailService;
  @Mock private AuditLogService auditLogService;

  private AdminUserService service;
  private UserPrincipal admin;

  @BeforeEach
  void setUp() {
    service =
        new AdminUserService(
            userRepository,
            businessUserRepository,
            businessRepository,
            passwordEncoder,
            subscriptionRepository,
            planRepository,
            businessRoleRepository,
            authService,
            emailService,
            auditLogService);
    admin =
        new UserPrincipal(
            UUID.randomUUID(), "admin@ecom360.test", null, "PLATFORM_ADMIN", null, true);
  }

  @Test
  void sendPasswordResetEmailsActiveUsers() {
    UUID userId = UUID.randomUUID();
    User user = User.create("Awa", "awa@example.com", "hash", null);
    user.setId(userId);
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(authService.createPasswordResetToken(userId)).thenReturn("raw-token");
    when(emailService.buildResetPasswordLink("raw-token")).thenReturn("https://app/reset");

    service.sendPasswordReset(userId, admin);

    verify(emailService).sendPasswordResetEmail("awa@example.com", "https://app/reset");
    verify(auditLogService)
        .log(
            any(),
            eq(admin.userId()),
            eq("PASSWORD_RESET_SENT"),
            eq("User"),
            eq(userId),
            any(),
            any());
  }

  @Test
  void sendPasswordResetRejectsDisabledUsers() {
    UUID userId = UUID.randomUUID();
    User user = User.create("Awa", "awa@example.com", "hash", null);
    user.setId(userId);
    user.deactivate();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> service.sendPasswordReset(userId, admin))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void getReturnsMappedUser() {
    UUID userId = UUID.randomUUID();
    User user = User.create("Awa", "awa@example.com", "hash", null);
    user.setId(userId);
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(businessUserRepository.findByUserId(userId)).thenReturn(List.of());

    var response = service.get(userId, admin);

    assertThat(response.email()).isEqualTo("awa@example.com");
    assertThat(response.status()).isEqualTo("active");
  }

  @Test
  void sendPasswordResetRejectsNonAdmin() {
    UserPrincipal merchant =
        new UserPrincipal(
            UUID.randomUUID(), "owner@test.com", UUID.randomUUID(), "PROPRIETAIRE", null, false);
    assertThatThrownBy(() -> service.sendPasswordReset(UUID.randomUUID(), merchant))
        .isInstanceOf(AccessDeniedException.class);
  }
}
