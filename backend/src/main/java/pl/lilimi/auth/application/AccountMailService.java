package pl.lilimi.auth.application;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import pl.lilimi.shared.i18n.CustomerMessages;
import pl.lilimi.shared.mail.MailSenderProperties;
import pl.lilimi.shop.PublicSiteProperties;
import pl.lilimi.shop.ShopProperties;

import java.time.Duration;

@Service
public class AccountMailService {

  private record Template(String action, String messageKey, Duration validity) {
  }

  private static final Template PASSWORD_RESET = new Template(
    "reset-password", "mail.passwordReset", PasswordResetService.TOKEN_VALIDITY
  );
  private static final Template EMAIL_VERIFICATION = new Template(
    "verify-email", "mail.emailVerification", EmailVerificationService.TOKEN_VALIDITY
  );

  private final ObjectProvider<JavaMailSender> mailSender;
  private final MailSenderProperties mailProperties;
  private final PublicSiteProperties site;
  private final ShopProperties shop;
  private final CustomerMessages messages;

  public AccountMailService(
    ObjectProvider<JavaMailSender> mailSender,
    MailSenderProperties mailProperties,
    PublicSiteProperties site,
    ShopProperties shop,
    CustomerMessages messages
  ) {
    this.mailSender = mailSender;
    this.mailProperties = mailProperties;
    this.site = site;
    this.shop = shop;
    this.messages = messages;
  }

  public void sendPasswordReset(String email, String rawToken, String language) {
    send(email, rawToken, language, PASSWORD_RESET);
  }

  public void sendEmailVerification(String email, String rawToken, String language) {
    send(email, rawToken, language, EMAIL_VERIFICATION);
  }

  private void send(
    String email,
    String rawToken,
    String language,
    Template template
  ) {
    var sender = mailSender.getIfAvailable();
    if (sender == null) {
      throw mailUnavailable();
    }

    var locale = messages.languageCode(language);
    var link = site.publicBaseUrl() + "/" + locale + "/account/" + template.action()
      + "#token=" + rawToken;

    var message = new SimpleMailMessage();
    message.setFrom(mailProperties.from());
    message.setTo(email);
    message.setSubject(messages.text(locale, template.messageKey() + ".subject", shop.name()));
    message.setText(messages.text(
      locale, template.messageKey() + ".body", shop.name(), link, formatValidity(locale, template.validity())
    ));

    try {
      sender.send(message);
    } catch (MailException exception) {
      throw mailUnavailable();
    }
  }

  private String formatValidity(String language, Duration validity) {
    if (validity.toMinutesPart() == 0) {
      return messages.text(language, "mail.validity.hours", validity.toHours());
    }
    return messages.text(language, "mail.validity.minutes", validity.toMinutes());
  }

  private ResponseStatusException mailUnavailable() {
    return new ResponseStatusException(
      HttpStatus.SERVICE_UNAVAILABLE,
      "EMAIL_DELIVERY_UNAVAILABLE"
    );
  }
}
