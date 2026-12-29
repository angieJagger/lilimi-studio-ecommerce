package pl.lilimi.inquiry.application;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.security.application.RequestRateLimiter;
import pl.lilimi.shared.mail.InquiryConfirmationProperties;

import java.time.Duration;

@Component
public class InquiryConfirmationRateLimiter {

  private static final String SCOPE =
    "inquiry-confirmation-recipient";

  private static final Duration WINDOW = Duration.ofHours(1);

  private final RequestRateLimiter limiter;
  private final InquiryConfirmationProperties properties;

  public InquiryConfirmationRateLimiter(
    RequestRateLimiter limiter,
    InquiryConfirmationProperties properties
  ) {
    this.limiter = limiter;
    this.properties = properties;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public boolean tryReserve(ProjectInquiry inquiry) {
    return limiter.reserve(
      SCOPE,
      inquiry.getEmail(),
      properties.recipientLimitPerHour(),
      WINDOW
    ) == 0;
  }
}
