package pl.lilimi.auth.application;

import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;

import java.util.Objects;

public final class AccountEmailPreparationException
  extends RuntimeException {

  private final transient Claim claim;

  public AccountEmailPreparationException(
    Claim claim,
    RuntimeException cause
  ) {
    super("Account email preparation failed", cause);
    this.claim = Objects.requireNonNull(claim, "Claim is required");
  }

  public Claim claim() {
    return claim;
  }
}
