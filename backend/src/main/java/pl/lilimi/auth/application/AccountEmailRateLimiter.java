package pl.lilimi.auth.application;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.persistence.AccountEmailRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Component
public class AccountEmailRateLimiter {

  private static final Duration COOLDOWN = Duration.ofMinutes(1);
  private static final Duration DAILY_WINDOW = Duration.ofHours(24);
  private static final long MAX_DAILY_MESSAGES = 5;

  private final AccountEmailRepository queue;

  public AccountEmailRateLimiter(AccountEmailRepository queue) {
    this.queue = queue;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public boolean isAllowed(
    UUID accountId,
    AccountEmailType type,
    Instant now
  ) {
    if (queue.countRequestedAfter(
      accountId,
      type,
      now.minus(COOLDOWN)
    ) > 0) {
      return false;
    }

    return queue.countRequestedAfter(
      accountId,
      type,
      now.minus(DAILY_WINDOW)
    ) < MAX_DAILY_MESSAGES;
  }
}
