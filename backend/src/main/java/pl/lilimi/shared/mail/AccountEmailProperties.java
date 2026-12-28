package pl.lilimi.shared.mail;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "lilimi.mail.account")
public record AccountEmailProperties(
  boolean enabled,

  @Min(1)
  @Max(10)
  int concurrency,

  @Min(1)
  @Max(1000)
  int queueCapacity,

  @Min(5)
  @Max(3600)
  int recoveryIntervalSeconds,

  @Min(1)
  @Max(500)
  int recoveryBatchSize
) {}
