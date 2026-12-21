package pl.lilimi.shop;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "lilimi.shop")
public record ShopProperties(
  @NotBlank String name,
  @NotBlank @Email String contactEmail,
  boolean demo
) {
}
