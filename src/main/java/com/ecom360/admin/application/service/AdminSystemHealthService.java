package com.ecom360.admin.application.service;

import com.ecom360.admin.application.dto.AdminSystemHealthResponse;
import com.ecom360.identity.infrastructure.security.UserPrincipal;
import com.ecom360.shared.domain.exception.AccessDeniedException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

@Service
public class AdminSystemHealthService {

  private final DataSource dataSource;
  private final Environment environment;

  public AdminSystemHealthService(DataSource dataSource, Environment environment) {
    this.dataSource = dataSource;
    this.environment = environment;
  }

  public AdminSystemHealthResponse getHealth(UserPrincipal p) {
    requirePlatformAdmin(p);
    List<AdminSystemHealthResponse.ServiceHealth> services = new ArrayList<>();
    services.add(
        new AdminSystemHealthResponse.ServiceHealth(
            "api", "API", "healthy", "Le service d'administration répond."));
    services.add(checkDatabase());
    services.add(checkMail());
    services.add(checkPaymentProvider());
    services.add(
        new AdminSystemHealthResponse.ServiceHealth(
            "cache", "Cache", "unknown", "Aucun contrôle d'état Caffeine n'est exposé."));
    services.add(
        new AdminSystemHealthResponse.ServiceHealth(
            "queue",
            "File de jobs",
            "unknown",
            "Aucun courtier de messages n'est configuré dans ce dépôt."));
    services.add(
        new AdminSystemHealthResponse.ServiceHealth(
            "cdn", "CDN", "unknown", "Aucun contrôle CDN n'est branché à l'API."));

    String overall = deriveOverall(services);
    return new AdminSystemHealthResponse(Instant.now(), overall, services);
  }

  private AdminSystemHealthResponse.ServiceHealth checkDatabase() {
    try (var connection = dataSource.getConnection()) {
      if (connection.isValid(2)) {
        return new AdminSystemHealthResponse.ServiceHealth(
            "database", "Base de données", "healthy", "Connexion PostgreSQL valide.");
      }
      return new AdminSystemHealthResponse.ServiceHealth(
          "database",
          "Base de données",
          "degraded",
          "La connexion a répondu mais n'est pas valide.");
    } catch (Exception e) {
      return new AdminSystemHealthResponse.ServiceHealth(
          "database", "Base de données", "down", "Impossible d'établir une connexion.");
    }
  }

  private AdminSystemHealthResponse.ServiceHealth checkMail() {
    String host = firstNonBlank(environment.getProperty("spring.mail.host"));
    if (host == null) {
      return new AdminSystemHealthResponse.ServiceHealth(
          "email", "E-mail", "unknown", "Aucun hôte SMTP n'est configuré.");
    }
    return new AdminSystemHealthResponse.ServiceHealth(
        "email", "E-mail", "healthy", "Hôte SMTP configuré.");
  }

  private AdminSystemHealthResponse.ServiceHealth checkPaymentProvider() {
    boolean enabled =
        Boolean.parseBoolean(environment.getProperty("app.payment.paydunya.enabled", "false"));
    String masterKey = firstNonBlank(environment.getProperty("app.payment.paydunya.master-key"));
    if (!enabled) {
      return new AdminSystemHealthResponse.ServiceHealth(
          "payments",
          "Paiements (PayDunya)",
          "unknown",
          "Le fournisseur est désactivé dans la configuration.");
    }
    if (masterKey == null) {
      return new AdminSystemHealthResponse.ServiceHealth(
          "payments",
          "Paiements (PayDunya)",
          "degraded",
          "PayDunya est activé mais les clés ne sont pas configurées.");
    }
    return new AdminSystemHealthResponse.ServiceHealth(
        "payments",
        "Paiements (PayDunya)",
        "healthy",
        "PayDunya est activé et une clé maître est présente.");
  }

  private static String deriveOverall(List<AdminSystemHealthResponse.ServiceHealth> services) {
    boolean down = services.stream().anyMatch(s -> "down".equals(s.status()));
    if (down) {
      return "down";
    }
    boolean degraded = services.stream().anyMatch(s -> "degraded".equals(s.status()));
    if (degraded) {
      return "degraded";
    }
    boolean healthy = services.stream().anyMatch(s -> "healthy".equals(s.status()));
    return healthy ? "healthy" : "unknown";
  }

  private static String firstNonBlank(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value;
  }

  private static void requirePlatformAdmin(UserPrincipal p) {
    if (p == null || !p.isPlatformAdmin()) {
      throw new AccessDeniedException("Platform admin only");
    }
  }
}
