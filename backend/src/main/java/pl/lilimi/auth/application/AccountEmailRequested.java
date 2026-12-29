package pl.lilimi.auth.application;

import java.util.Objects;
import java.util.UUID;

public record AccountEmailRequested(UUID emailId) {

  public AccountEmailRequested {
    Objects.requireNonNull(emailId, "Email ID is required");
  }
}
