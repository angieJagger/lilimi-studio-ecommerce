package pl.lilimi.security.application;

import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class PublicFormRateLimiter {

  private final RequestRateLimiter limiter;
  private static final int INQUIRY_ATTEMPTS = 5;
  private static final Duration INQUIRY_WINDOW =
    Duration.ofMinutes(15);
  private static final int REGISTRATION_ATTEMPTS = 10;
  private static final Duration REGISTRATION_WINDOW =
    Duration.ofHours(1);
  private static final int PASSWORD_RESET_ATTEMPTS = 10;
  private static final Duration PASSWORD_RESET_WINDOW =
    Duration.ofMinutes(15);
  private static final int VERIFICATION_RESEND_ATTEMPTS = 10;
  private static final Duration VERIFICATION_RESEND_WINDOW =
    Duration.ofMinutes(15);
  private static final int ORDER_REQUEST_ATTEMPTS = 60;
  private static final Duration ORDER_REQUEST_WINDOW = Duration.ofMinutes(15);
  private static final int ORDER_ATTEMPTS = 10;
  private static final Duration ORDER_WINDOW =
    Duration.ofMinutes(15);

  private static final int DOWNLOAD_LINK_ATTEMPTS = 5;

  private static final Duration DOWNLOAD_LINK_WINDOW =
    Duration.ofMinutes(15);

  public PublicFormRateLimiter(RequestRateLimiter limiter) {
    this.limiter = limiter;
  }

  public long reserveDownloadLink(String source) {
    return limiter.reserve(
      "download-link-source",
      source,
      DOWNLOAD_LINK_ATTEMPTS,
      DOWNLOAD_LINK_WINDOW
    );
  }

  public long reserveInquiry(String source) {
    return limiter.reserve(
      "inquiry-source",
      source,
      INQUIRY_ATTEMPTS,
      INQUIRY_WINDOW
    );
  }

  public long reserveRegistration(String source) {
    return limiter.reserve(
      "registration-source",
      source,
      REGISTRATION_ATTEMPTS,
      REGISTRATION_WINDOW
    );
  }

  public long reservePasswordReset(String source) {
    return limiter.reserve(
      "password-reset-source",
      source,
      PASSWORD_RESET_ATTEMPTS,
      PASSWORD_RESET_WINDOW
    );
  }

  public long reserveVerificationResend(String source) {
    return limiter.reserve(
      "verification-resend-source",
      source,
      VERIFICATION_RESEND_ATTEMPTS,
      VERIFICATION_RESEND_WINDOW
    );
  }

  public long reserveQuantityCheck(String source) {
    return limiter.reserve("quantity-check-source", source, 60, Duration.ofMinutes(1));
  }

  public long reserveOrderRequest(String source) {
    return limiter.reserve("order-request-source", source, ORDER_REQUEST_ATTEMPTS, ORDER_REQUEST_WINDOW);
  }

  public long reserveOrder(String source) {
    return limiter.reserve(
      "order-source",
      source,
      ORDER_ATTEMPTS,
      ORDER_WINDOW
    );
  }
}
