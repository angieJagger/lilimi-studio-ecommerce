package pl.lilimi.payment.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class PaymentMethodLookupPolicy {

  private static final List<Duration> RETRY_DELAYS = List.of(
    Duration.ofMinutes(1),
    Duration.ofMinutes(5),
    Duration.ofMinutes(15),
    Duration.ofHours(1)
  );

  public static final int MAX_ATTEMPTS = RETRY_DELAYS.size() + 1;

  private PaymentMethodLookupPolicy() {
  }

  public static boolean canLookup(PaymentAttempt attempt) {
    return attempt.getStatus() == PaymentAttemptStatus.SUCCEEDED
      && attempt.getPaymentMethodType() == null
      && !attempt.isPaymentMethodLookupPermanentlyFailed()
      && attempt.getPaymentMethodLookupAttempts() < MAX_ATTEMPTS;
  }

  public static Optional<Instant> nextAttemptAt(
    int failureCount,
    Instant now
  ) {
    if (failureCount < 1) {
      throw new IllegalArgumentException(
        "Failure count must be positive"
      );
    }

    if (failureCount >= MAX_ATTEMPTS) {
      return Optional.empty();
    }

    return Optional.of(
      now.plus(RETRY_DELAYS.get(failureCount - 1))
    );
  }
}
