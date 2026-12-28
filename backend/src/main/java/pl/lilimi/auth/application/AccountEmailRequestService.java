package pl.lilimi.auth.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.persistence.AccountEmailRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class AccountEmailRequestService {

  private final AccountEmailRepository queue;
  private final AccountEmailRateLimiter rateLimiter;
  private final Clock clock;

  public AccountEmailRequestService(
    AccountEmailRepository queue,
    AccountEmailRateLimiter rateLimiter,
    Clock clock
  ) {
    this.queue = queue;
    this.rateLimiter = rateLimiter;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<UUID> create(
    UserAccount account,
    AccountEmailType type,
    String language
  ) {
    Objects.requireNonNull(account, "Account is required");
    Objects.requireNonNull(type, "Email type is required");

    var now = clock.instant();

    if (!rateLimiter.isAllowed(account.getId(), type, now)) {
      return Optional.empty();
    }

    var emailId = queue.enqueue(
      account,
      type,
      resolveLanguage(language),
      now,
      now.plus(requestValidity(type))
    );

    return Optional.of(emailId);
  }

  private Duration requestValidity(AccountEmailType type) {
    return switch (type) {
      case PASSWORD_RESET -> PasswordResetService.TOKEN_VALIDITY;
      case EMAIL_VERIFICATION -> EmailVerificationService.TOKEN_VALIDITY;
    };
  }

  private String resolveLanguage(String language) {
    return "pl".equals(language) ? "pl" : "en";
  }
}
