package pl.lilimi.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class AccountEmailRetryPolicy {

  private static final List<Duration> RETRY_DELAYS = List.of(
    Duration.ofSeconds(30),
    Duration.ofMinutes(1),
    Duration.ofMinutes(2),
    Duration.ofMinutes(5),
    Duration.ofMinutes(15),
    Duration.ofHours(1),
    Duration.ofHours(4)
  );

  public static final int MAX_ATTEMPTS = RETRY_DELAYS.size() + 1;

  private AccountEmailRetryPolicy() {
  }

  public static Optional<Instant> nextAttemptAt(
    int attempts,
    Instant now,
    Instant expiresAt
  ) {
    Objects.requireNonNull(now, "Current time is required");
    Objects.requireNonNull(expiresAt, "Expiration time is required");

    if (attempts < 1) {
      throw new IllegalArgumentException(
        "Attempt count must be positive"
      );
    }

    if (attempts >= MAX_ATTEMPTS) {
      return Optional.empty();
    }

    var nextAttempt = now.plus(RETRY_DELAYS.get(attempts - 1));

    return nextAttempt.isBefore(expiresAt)
      ? Optional.of(nextAttempt)
      : Optional.empty();
  }
}
