package pl.lilimi.auth.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.NoSuchMessageException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.auth.application.AccountEmailPreparationService.PreparedEmail;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
public class AccountEmailProcessor {

  private static final Logger log =
    LoggerFactory.getLogger(AccountEmailProcessor.class);

  private final AccountEmailPreparationService preparationService;
  private final AccountEmailRepository queue;
  private final AccountMailService mailService;
  private final Clock clock;

  public AccountEmailProcessor(
    AccountEmailPreparationService preparationService,
    AccountEmailRepository queue,
    AccountMailService mailService,
    Clock clock
  ) {
    this.preparationService = preparationService;
    this.queue = queue;
    this.mailService = mailService;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void process(UUID id) {
    Objects.requireNonNull(id, "Email ID is required");

    Optional<PreparedEmail> prepared;

    try {
      prepared = preparationService.prepare(id);
    } catch (AccountEmailPreparationException exception) {
      handlePreparationFailure(exception);
      return;
    }

    prepared.ifPresent(this::deliver);
  }

  private void handlePreparationFailure(
    AccountEmailPreparationException exception
  ) {
    var claim = exception.claim();

    if (!queue.recordPreparationFailure(claim, clock.instant())) {
      log.warn(
        "Account email preparation failure rejected for email {}",
        claim.id()
      );
      return;
    }

    log.warn(
      "Account email preparation failed for email {}, attempt {}, cause {}",
      claim.id(),
      claim.attempts(),
      exception.getCause().getClass().getSimpleName()
    );
  }

  private void deliver(PreparedEmail prepared) {
    var claim = prepared.claim();

    try {
      send(prepared);
    } catch (
      AccountMailSenderUnavailableException
      | MailException
      | NoSuchMessageException
      | IllegalArgumentException exception
    ) {
      handleFailure(claim, classifyFailure(exception));
      return;
    }

    if (!queue.complete(claim, clock.instant())) {
      log.warn(
        "Account email completion rejected for email {}",
        claim.id()
      );
    }
  }

  private void send(PreparedEmail prepared) {
    var claim = prepared.claim();

    switch (claim.type()) {
      case PASSWORD_RESET -> mailService.sendPasswordReset(
        prepared.email(),
        prepared.rawToken(),
        claim.language()
      );
      case EMAIL_VERIFICATION -> mailService.sendEmailVerification(
        prepared.email(),
        prepared.rawToken(),
        claim.language()
      );
    }
  }

  private String classifyFailure(RuntimeException exception) {
    return switch (exception) {
      case AccountMailSenderUnavailableException _ ->
        "SMTP_UNAVAILABLE";
      case MailAuthenticationException _ ->
        "SMTP_AUTHENTICATION_FAILED";
      case MailPreparationException _ ->
        "MESSAGE_PREPARATION_FAILED";
      case NoSuchMessageException _ ->
        "MESSAGE_TRANSLATION_MISSING";
      case IllegalArgumentException _ ->
        "MESSAGE_PREPARATION_FAILED";
      case MailException _ ->
        "MAIL_SEND_FAILED";
      default -> throw exception;
    };
  }

  private void handleFailure(Claim claim, String errorCode) {
    if (!queue.recordFailure(claim, clock.instant(), errorCode)) {
      log.warn(
        "Account email failure rejected for email {}",
        claim.id()
      );
      return;
    }

    log.warn(
      "Account email delivery failed for email {}, attempt {}, code {}",
      claim.id(),
      claim.attempts(),
      errorCode
    );
  }
}
