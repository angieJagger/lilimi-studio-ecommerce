package pl.lilimi.shared.mail;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "lilimi.mail.inquiry-confirmation")
public record InquiryConfirmationProperties(
  boolean enabled,

  @Min(1)
  int recoveryIntervalMinutes,

  @Min(1)
  @Max(500)
  int recoveryBatchSize,

  @Min(1)
  int recipientLimitPerHour
) {}
