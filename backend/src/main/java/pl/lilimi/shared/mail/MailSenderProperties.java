package pl.lilimi.shared.mail;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "lilimi.mail")
public record MailSenderProperties(
  @NotBlank @Email String from
) {
}
