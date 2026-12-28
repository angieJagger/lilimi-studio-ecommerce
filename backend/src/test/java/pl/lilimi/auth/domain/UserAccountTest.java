package pl.lilimi.auth.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserAccountTest {

  @Test
  void shouldAllowPasswordResetWhenVerificationIsNotRequired() {
    var account = customer();

    assertThat(account.canResetPassword()).isTrue();
    assertThat(account.canReceiveEmailVerification()).isFalse();
  }

  @Test
  void shouldAllowVerificationForUnverifiedCustomer() {
    var account = customer();
    account.requireEmailVerification();

    assertThat(account.canResetPassword()).isFalse();
    assertThat(account.canReceiveEmailVerification()).isTrue();
  }

  @Test
  void shouldAllowPasswordResetAfterEmailVerification() {
    var account = customer();
    account.requireEmailVerification();
    account.verifyEmail();

    assertThat(account.canResetPassword()).isTrue();
    assertThat(account.canReceiveEmailVerification()).isFalse();
  }

  @Test
  void shouldRejectPasswordResetForDisabledCustomer() {
    var account = customer();
    account.disable();

    assertThat(account.canResetPassword()).isFalse();
  }

  @Test
  void shouldRejectVerificationForDisabledCustomer() {
    var account = customer();
    account.requireEmailVerification();
    account.disable();

    assertThat(account.canReceiveEmailVerification()).isFalse();
  }

  @Test
  void shouldRejectBothOperationsForAdministrator() {
    var account = new UserAccount(
      "admin@example.com",
      "test-password-hash",
      UserRole.ADMIN
    );

    assertThat(account.canResetPassword()).isFalse();
    assertThat(account.canReceiveEmailVerification()).isFalse();
  }

  private UserAccount customer() {
    return new UserAccount(
      "customer@example.com",
      "test-password-hash",
      UserRole.CUSTOMER
    );
  }
}
