package com.ecom360.shared.infrastructure.mail;

import jakarta.mail.internet.MimeMessage;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;

/**
 * Sends transactional emails (password reset, invitation). When SMTP is not
 * configured (MAIL_HOST
 * empty), logs the email instead of sending.
 */
@Service
public class EmailService {

  private static final Logger log = LoggerFactory.getLogger(EmailService.class);
  private static final String BRAND = "360 PME Commerce";
  private static final String SIGN_OFF = "Cordialement,\nL’équipe 360 PME Commerce";
  private static final int READABLE_REASON_MAX = 160;

  private final JavaMailSender mailSender;
  private final MailTemplateRenderer mailTemplates;
  private final String appUrl;
  private final String mailFrom;

  public EmailService(
      @Autowired(required = false) JavaMailSender mailSender,
      MailTemplateRenderer mailTemplates,
      @Value("${app.url:http://localhost:5173}") String appUrl,
      @Value("${spring.mail.from:noreply@ecom360.local}") String mailFrom) {
    this.mailSender = mailSender;
    this.mailTemplates = mailTemplates;
    this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    this.mailFrom = mailFrom;
  }

  private static String subject(String result) {
    return BRAND + " — " + result;
  }

  private Context mailContext(String preheader) {
    Context ctx = new Context(Locale.FRENCH);
    ctx.setVariable("appUrl", appUrl);
    ctx.setVariable("preheader", preheader);
    return ctx;
  }

  public void sendPasswordResetEmail(String to, String resetLink) {
    String subject = subject("Réinitialisez votre mot de passe");
    String plain = """
        Bonjour,

        Choisissez un nouveau mot de passe.

        Une réinitialisation a été demandée pour votre compte 360 PME Commerce.
        Ce lien expire dans 24 heures :
        %s

        Si vous n’êtes pas à l’origine de cette demande, ignorez cet email.
        Votre mot de passe actuel reste inchangé.

        %s
        """
        .formatted(resetLink, SIGN_OFF);

    Context ctx = mailContext("Ce lien est valable 24 heures.");
    ctx.setVariable("resetLink", resetLink);
    send(to, subject, plain, mailTemplates.render("mail/password-reset", ctx));
  }

  /** Accusé de réception d'une demande de démo. */
  public void sendDemoRequestReceivedEmail(String to, String fullName, String businessName) {
    String subject = subject("Demande enregistrée");
    String plain = """
        Bonjour %s,

        Demande enregistrée.
        Nous avons bien reçu la demande de démo pour « %s ».

        Nous vous répondons sous 48 heures ouvrées. Vous recevrez alors :
        - un lien pour définir votre mot de passe
        - l’accès à votre essai gratuit

        %s
        """
        .formatted(fullName, businessName, SIGN_OFF);

    Context ctx = mailContext("Réponse sous 48 heures ouvrées.");
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable(
        "ackLine", "Nous avons bien reçu la demande de démo pour « %s ».".formatted(businessName));
    ctx.setVariable(
        "followUpLine", "Nous vous répondons sous 48 heures ouvrées. Vous recevrez alors :");
    ctx.setVariable(
        "bulletLines",
        List.of("Un lien pour définir votre mot de passe", "L’accès à votre essai gratuit"));
    send(to, subject, plain, mailTemplates.render("mail/demo-request-received", ctx));
  }

  /** Refus de demande démo (motif optionnel). */
  public void sendDemoRequestRejectedEmail(String to, String fullName, String reasonOrNull) {
    String subject = subject("Pas de démo pour le moment");
    boolean hasReason = reasonOrNull != null && !reasonOrNull.isBlank();
    String reasonBlock = hasReason ? "\nPrécision : " + reasonOrNull.strip() + "\n" : "\n";
    String plain = """
        Bonjour %s,

        Pas de démo pour le moment.
        Nous ne pouvons pas ouvrir de démo à ce stade.%s
        Si votre situation change, réécrivez-nous. Nous vous indiquerons la formule adaptée.

        %s
        """
        .formatted(fullName, reasonBlock, SIGN_OFF);

    Context ctx = mailContext("Réécrivez-nous si votre situation change.");
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("hasReason", hasReason);
    ctx.setVariable("reasonLine", hasReason ? "Précision : " + reasonOrNull.strip() : "");
    send(to, subject, plain, mailTemplates.render("mail/demo-request-rejected", ctx));
  }

  public void sendInvitationEmail(
      String to, String fullName, String businessName, String setPasswordLink) {
    sendInvitationEmail(to, fullName, businessName, setPasswordLink, null, null);
  }

  /**
   * Employee invite. The mailbox stays the verified platform sender, because most
   * businesses use
   * Gmail and Gmail rejects mail that pretends to be sent from their address.
   * {@code replyToEmail}
   * is the business address, and {@code fromName} is the name shown in the inbox.
   */
  public void sendInvitationEmail(
      String to,
      String fullName,
      String businessName,
      String setPasswordLink,
      String replyToEmail,
      String fromName) {
    String subject = subject(businessName + " vous invite");
    String plain = """
        Bonjour %s,

        %s vous invite.
        Un administrateur vous a ouvert un accès.

        Accepter l’invitation :
        %s

        Ce lien expire dans 24 heures. Après activation, vous verrez uniquement
        les espaces qui vous ont été attribués.

        %s
        """
        .formatted(fullName, businessName, setPasswordLink, SIGN_OFF);

    Context ctx = mailContext("Ce lien expire dans 24 heures.");
    ctx.setVariable("heading", businessName + " vous invite");
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("inviteLine", "Un administrateur vous a ouvert un accès.");
    ctx.setVariable("setPasswordLink", setPasswordLink);
    send(
        to,
        subject,
        plain,
        mailTemplates.render("mail/invitation", ctx),
        replyToEmail,
        fromName);
  }

  private void send(String to, String subject, String plainText, String htmlBody) {
    send(to, subject, plainText, htmlBody, null, null);
  }

  private void send(
      String to,
      String subject,
      String plainText,
      String htmlBody,
      String replyTo,
      String fromName) {
    if (mailSender != null) {
      try {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
        helper.setTo(to);
        helper.setSubject(subject);
        if (fromName == null || fromName.isBlank()) {
          helper.setFrom(mailFrom);
        } else {
          helper.setFrom(mailFrom, fromName);
        }
        if (replyTo != null && !replyTo.isBlank()) {
          helper.setReplyTo(replyTo);
        }
        helper.setText(plainText, htmlBody);
        mailSender.send(msg);
        log.info("Email sent to {}", to);
      } catch (Exception e) {
        log.warn("Failed to send email to {}: {} — falling back to log", to, e.getMessage());
        logEmail(to, subject, plainText);
      }
    } else {
      logEmail(to, subject, plainText);
    }
  }

  private void logEmail(String to, String subject, String body) {
    log.info("Email (SMTP not configured) — To: {}, Subject: {}\n---\n{}\n---", to, subject, body);
  }

  public String buildResetPasswordLink(String rawToken) {
    return appUrl + "/reset-password?token=" + rawToken;
  }

  public String buildSubscriptionSettingsLink() {
    return appUrl + "/settings/subscription";
  }

  /** Base app URL for post-login links (SPA home). */
  public String buildAppHomeLink() {
    return appUrl + "/";
  }

  public void sendSubscriptionPeriodReminderEmail(
      String to,
      String fullName,
      boolean trialing,
      boolean cancellingAtPeriodEnd,
      int daysLeft,
      String periodEndFormattedFr,
      String subscriptionUrl) {
    String subject;
    String plain;
    String heading;
    String detailLine;
    String ctaLabel;
    String preheader;

    if (cancellingAtPeriodEnd) {
      subject = subject("Votre accès se termine le " + periodEndFormattedFr);
      heading = "Accès jusqu’au " + periodEndFormattedFr;
      detailLine = "Vous avez demandé la fin de l’abonnement. L’accès reste ouvert jusqu’au "
          + periodEndFormattedFr
          + ".";
      ctaLabel = "Réactiver l’abonnement";
      preheader = "L’accès reste ouvert jusqu’à cette date.";
      plain = subscriptionPlain(fullName, heading, detailLine, subscriptionUrl);
    } else if (trialing) {
      subject = subject("Votre essai se termine le " + periodEndFormattedFr);
      heading = daysLeft == 1
          ? "Votre essai se termine demain"
          : "Il reste %d jours d’essai".formatted(daysLeft);
      detailLine = "L’essai de votre espace se termine le "
          + periodEndFormattedFr
          + ". Choisissez un plan pour conserver vos données et continuer sans interruption.";
      ctaLabel = "Choisir un plan";
      preheader = "Choisissez un plan pour éviter une interruption.";
      plain = subscriptionPlain(fullName, heading, detailLine, subscriptionUrl);
    } else {
      subject = subject("Renouvellement le " + periodEndFormattedFr);
      heading = "Renouvellement le " + periodEndFormattedFr;
      detailLine = "Votre période actuelle se termine le "
          + periodEndFormattedFr
          + ". Vérifiez votre moyen de paiement pour éviter une interruption.";
      ctaLabel = "Voir l’abonnement";
      preheader = "Sans action, l’accès peut être interrompu.";
      plain = subscriptionPlain(fullName, heading, detailLine, subscriptionUrl);
    }

    Context ctx = mailContext(preheader);
    ctx.setVariable("heading", heading);
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("detailLine", detailLine);
    ctx.setVariable("subscriptionUrl", subscriptionUrl);
    ctx.setVariable("ctaLabel", ctaLabel);
    send(to, subject, plain, mailTemplates.render("mail/subscription-reminder", ctx));
  }

  public void sendSubscriptionExpiredEmail(
      String to, String fullName, boolean wasTrialing, String subscriptionUrl) {
    String subject;
    String heading;
    String detailLine;
    String ctaLabel;
    String preheader;
    if (wasTrialing) {
      subject = subject("Votre essai est terminé");
      heading = "Votre essai est terminé";
      detailLine = "Votre essai est terminé. Choisissez un plan pour retrouver l’accès à vos"
          + " magasins, produits et ventes.";
      ctaLabel = "Choisir un plan";
      preheader = "Choisissez un plan pour retrouver l’accès.";
    } else {
      subject = subject("Votre abonnement est expiré");
      heading = "Votre abonnement est expiré";
      detailLine = "Votre abonnement est expiré. Renouvelez-le pour rétablir l’accès.";
      ctaLabel = "Renouveler l’abonnement";
      preheader = "Renouvelez-le pour rétablir l’accès.";
    }
    String plain = subscriptionPlain(fullName, heading, detailLine, subscriptionUrl);

    Context ctx = mailContext(preheader);
    ctx.setVariable("heading", heading);
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("detailLine", detailLine);
    ctx.setVariable("subscriptionUrl", subscriptionUrl);
    ctx.setVariable("ctaLabel", ctaLabel);
    send(to, subject, plain, mailTemplates.render("mail/subscription-reminder", ctx));
  }

  public void sendSubscriptionCheckoutPaidEmail(
      String to,
      String fullName,
      String planName,
      String cycleLabel,
      String periodEndFormattedFr,
      String subscriptionUrl) {
    String subject = subject(planName + " est actif");
    String detailLine = "Le plan "
        + planName
        + " ("
        + cycleLabel
        + ") est actif jusqu’au "
        + periodEndFormattedFr
        + ".";
    String plain = subscriptionPlain(fullName, "Paiement confirmé", detailLine, subscriptionUrl);

    Context ctx = mailContext("Actif jusqu’au " + periodEndFormattedFr + ".");
    ctx.setVariable("heading", "Paiement confirmé");
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("detailLine", detailLine);
    ctx.setVariable("subscriptionUrl", subscriptionUrl);
    ctx.setVariable("ctaLabel", "Voir l’abonnement");
    send(to, subject, plain, mailTemplates.render("mail/subscription-reminder", ctx));
  }

  public void sendSubscriptionCheckoutFailedEmail(
      String to, String fullName, String reason, String subscriptionUrl) {
    String subject = subject("Le paiement n’a pas abouti");
    String detailLine = paymentFailureDetail(reason);
    String plain = subscriptionPlain(fullName, "Paiement non abouti", detailLine, subscriptionUrl);

    Context ctx = mailContext("Aucun accès supplémentaire n’a été activé.");
    ctx.setVariable("heading", "Paiement non abouti");
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("detailLine", detailLine);
    ctx.setVariable("subscriptionUrl", subscriptionUrl);
    ctx.setVariable("ctaLabel", "Réessayer le paiement");
    send(to, subject, plain, mailTemplates.render("mail/subscription-reminder", ctx));
  }

  public void sendWelcomeAfterSignupEmail(
      String to,
      String fullName,
      String businessName,
      String trialEndFormattedFrOrNull,
      String dashboardUrl) {
    boolean trial = trialEndFormattedFrOrNull != null && !trialEndFormattedFrOrNull.isBlank();
    String subject = subject("Votre espace est prêt");
    String trialLine = trial
        ? "Votre essai est ouvert jusqu’au "
            + trialEndFormattedFrOrNull
            + ". Aucun paiement n’est requis avant cette date."
        : "Votre abonnement est actif.";
    String subscriptionUrl = buildSubscriptionSettingsLink();
    String plain = """
        Bonjour %s,

        Votre espace est prêt.
        L’espace « %s » est ouvert.
        %s

        Pour commencer :
        • Créez votre premier magasin
        • Ajoutez produits et catégories
        • Enregistrez vos premières ventes

        Gérer l’abonnement :
        %s

        Accéder au tableau de bord :
        %s

        %s
        """
        .formatted(fullName, businessName, trialLine, subscriptionUrl, dashboardUrl, SIGN_OFF);

    Context ctx = mailContext(
        trial
            ? "Essai gratuit jusqu’au "
                + trialEndFormattedFrOrNull
                + ". Aucun paiement avant cette date."
            : "Votre abonnement est actif.");
    ctx.setVariable("greetingLine", "Bonjour " + fullName + ",");
    ctx.setVariable("readyLine", "L’espace « " + businessName + " » est ouvert.");
    ctx.setVariable("trialOrActiveLine", trialLine);
    ctx.setVariable("subscriptionUrl", subscriptionUrl);
    ctx.setVariable("dashboardUrl", dashboardUrl);
    ctx.setVariable(
        "starterLines",
        List.of(
            "Créez votre premier magasin",
            "Ajoutez produits et catégories",
            "Enregistrez vos premières ventes"));

    send(to, subject, plain, mailTemplates.render("mail/welcome-signup", ctx));
  }

  public void sendBillingReminderEmail(
      String to, String fullName, String heading, String body, String actionUrl) {
    String subject = subject(heading);
    String link = actionUrl != null && !actionUrl.isBlank() ? actionUrl.strip() : "";
    boolean hasAction = !link.isEmpty();
    boolean named = fullName != null && !fullName.isBlank();
    String plain = (named ? "Bonjour %s,\n\n".formatted(fullName) : "Bonjour,\n\n")
        + heading
        + "\n"
        + body.strip()
        + (hasAction ? "\n\n" + link : "")
        + "\n\n"
        + SIGN_OFF;

    Context ctx = mailContext(body.strip());
    ctx.setVariable("heading", heading);
    ctx.setVariable("greetingLine", named ? "Bonjour " + fullName + "," : "Bonjour,");
    ctx.setVariable("bodyHtml", MailHtml.escapedWithBr(body.strip()));
    ctx.setVariable("hasAction", hasAction);
    ctx.setVariable("actionUrl", link);
    ctx.setVariable("ctaLabel", "Voir la facturation");
    send(to, subject, plain, mailTemplates.render("mail/billing-reminder", ctx));
  }

  public void sendMaintenanceNoticeEmail(
      String to,
      String businessName,
      String title,
      String message,
      String maintenanceWindowOrBlank,
      String statusPageUrl) {
    boolean named = businessName != null && !businessName.isBlank();
    boolean hasWindow = maintenanceWindowOrBlank != null && !maintenanceWindowOrBlank.isBlank();
    String link = statusPageUrl != null && !statusPageUrl.isBlank() ? statusPageUrl : buildAppHomeLink();
    String windowBlock = hasWindow ? maintenanceWindowOrBlank.strip() + "\n\n" : "";
    String salute = named ? businessName : "";
    String plain = """
        %s

        %s

        %s
        %sSuivre l’état du service :
        %s

        %s
        """
        .formatted(
            named ? "Bonjour " + salute + "," : "Bonjour,",
            title,
            message,
            windowBlock,
            link,
            SIGN_OFF);

    Context ctx = mailContext(hasWindow ? maintenanceWindowOrBlank.strip() : "Suivez l’état du service.");
    ctx.setVariable("title", title);
    ctx.setVariable("greetingLine", named ? "Bonjour " + salute + "," : "Bonjour,");
    ctx.setVariable("messageHtml", MailHtml.escapedWithBr(message));
    ctx.setVariable("hasWindow", hasWindow);
    ctx.setVariable("windowText", hasWindow ? maintenanceWindowOrBlank.strip() : "");
    ctx.setVariable("statusLink", link);
    send(to, subject(title), plain, mailTemplates.render("mail/maintenance-notice", ctx));
  }

  private static String subscriptionPlain(
      String fullName, String heading, String detailLine, String subscriptionUrl) {
    return """
        Bonjour %s,

        %s
        %s

        %s

        %s
        """
        .formatted(fullName, heading, detailLine, subscriptionUrl, SIGN_OFF);
  }

  /**
   * Gateway reasons are often stack traces or JSON. Only a short, plain sentence
   * is shown to the
   * customer.
   */
  private static String paymentFailureDetail(String reason) {
    String human = "Le paiement n’a pas abouti. Aucun accès supplémentaire n’a été activé.";
    String readable = readablePaymentReason(reason);
    if (readable.isEmpty()) {
      return human;
    }
    return human + " Détail : " + readable;
  }

  private static String readablePaymentReason(String reason) {
    if (reason == null) {
      return "";
    }
    String trimmed = reason.strip();
    if (trimmed.isEmpty() || trimmed.length() > READABLE_REASON_MAX || trimmed.indexOf('\n') >= 0) {
      return "";
    }
    String lower = trimmed.toLowerCase(Locale.ROOT);
    if (trimmed.indexOf('{') >= 0
        || trimmed.indexOf('}') >= 0
        || lower.contains("exception")
        || lower.contains("at com.")
        || lower.contains("stack")) {
      return "";
    }
    return trimmed;
  }
}
