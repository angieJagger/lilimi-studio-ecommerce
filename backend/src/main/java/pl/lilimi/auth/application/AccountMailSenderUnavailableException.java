package pl.lilimi.auth.application;

public final class AccountMailSenderUnavailableException
  extends RuntimeException {

  public AccountMailSenderUnavailableException() {
    super("Account mail sender is unavailable");
  }
}
