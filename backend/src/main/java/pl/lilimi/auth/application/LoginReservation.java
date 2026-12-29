package pl.lilimi.auth.application;

import pl.lilimi.security.application.RequestRateLimiter.Accepted;

import java.util.Objects;

public sealed interface LoginReservation {

  record Admitted(Accepted reservation) implements LoginReservation {

    public Admitted {
      Objects.requireNonNull(reservation, "Reservation is required");
    }
  }

  record AccountLimited(long retryAfterSeconds)
    implements LoginReservation {

    public AccountLimited {
      validateRetryDelay(retryAfterSeconds);
    }
  }

  record SourceLimited(long retryAfterSeconds)
    implements LoginReservation {

    public SourceLimited {
      validateRetryDelay(retryAfterSeconds);
    }
  }

  private static void validateRetryDelay(long retryAfterSeconds) {
    if (retryAfterSeconds < 1) {
      throw new IllegalArgumentException(
        "Retry delay must be positive"
      );
    }
  }
}
