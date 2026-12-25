package pl.lilimi.shared.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "lilimi.mail.inquiry-confirmation")
public record InquiryConfirmationProperties(
  boolean enabled
) {}
