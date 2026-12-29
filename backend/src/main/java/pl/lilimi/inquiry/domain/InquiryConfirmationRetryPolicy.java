package pl.lilimi.inquiry.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class InquiryConfirmationRetryPolicy {

  private static final List<Duration> RETRY_DELAYS = List.of(
    Duration.ofMinutes(1),
    Duration.ofMinutes(5),
    Duration.ofMinutes(15),
    Duration.ofHours(1)
  );

  public static final int MAX_ATTEMPTS = RETRY_DELAYS.size() + 1;

  private InquiryConfirmationRetryPolicy() {
  }

  public static Optional<Instant> nextAttemptAt(
    int attempts,
    Instant now
  ) {
    Objects.requireNonNull(now, "Current time is required");

    if (attempts < 1) {
      throw new IllegalArgumentException(
        "Attempt count must be positive"
      );
    }

    if (attempts >= MAX_ATTEMPTS) {
      return Optional.empty();
    }

    return Optional.of(
      now.plus(RETRY_DELAYS.get(attempts - 1))
    );
  }
}
