package pl.lilimi.auth.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.security.application.RequestRateLimiter;
import pl.lilimi.security.application.RequestRateLimiter.Accepted;
import pl.lilimi.security.application.RequestRateLimiter.Rejected;

import java.time.Duration;
import java.util.Locale;

@Service
public class LoginRateLimiter {

  private final RequestRateLimiter limiter;
  private final int accountAttempts;
  private final int verifiedAccountAttempts;
  private final int sourceAttempts;
  private final Duration window;

  public LoginRateLimiter(
    RequestRateLimiter limiter,
    @Value("${lilimi.security.login.account-attempts:5}")
    int accountAttempts,
    @Value("${lilimi.security.login.verified-account-attempts:5}")
    int verifiedAccountAttempts,
    @Value("${lilimi.security.login.source-attempts:30}")
    int sourceAttempts,
    @Value("${lilimi.security.login.window-seconds:300}")
    int windowSeconds
  ) {
    if (
      accountAttempts < 1 ||
        verifiedAccountAttempts < 1 ||
        sourceAttempts < 1 ||
        windowSeconds < 1 ||
        windowSeconds > 3600
    ) {
      throw new IllegalArgumentException(
        "Invalid login rate limit configuration"
      );
    }

    this.limiter = limiter;
    this.accountAttempts = accountAttempts;
    this.verifiedAccountAttempts = verifiedAccountAttempts;
    this.sourceAttempts = sourceAttempts;
    this.window = Duration.ofSeconds(windowSeconds);
  }

  @Transactional
  public LoginReservation reserveLogin(String email, String source) {
    long sourceRetry = limiter.reserve(
      "source",
      source,
      sourceAttempts,
      window
    );

    if (sourceRetry > 0) {
      return new LoginReservation.SourceLimited(sourceRetry);
    }

    return reserveAccount("account", email, accountAttempts);
  }

  /**
   * Reserves an extra attempt after additional verification.
   * The source limit has already been charged by {@link #reserveLogin}.
   */
  @Transactional
  public LoginReservation reserveVerifiedLogin(String email) {
    return reserveAccount(
      "verified-account",
      email,
      verifiedAccountAttempts
    );
  }

  private LoginReservation reserveAccount(
    String scope,
    String email,
    int attempts
  ) {
    String normalizedEmail = email == null
      ? ""
      : email.trim().toLowerCase(Locale.ROOT);

    return switch (limiter.reserveReleasable(
      scope,
      normalizedEmail,
      attempts,
      window
    )) {
      case Accepted accepted ->
        new LoginReservation.Admitted(accepted);

      case Rejected(var retryAfterSeconds) ->
        new LoginReservation.AccountLimited(retryAfterSeconds);
    };
  }
}
