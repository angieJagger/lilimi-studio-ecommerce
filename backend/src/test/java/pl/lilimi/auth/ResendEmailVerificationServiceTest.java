package pl.lilimi.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.lilimi.auth.application.AccountEmailDispatcher;
import pl.lilimi.auth.application.ResendEmailVerificationService;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.util.Optional;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResendEmailVerificationServiceTest {

  private static final String EMAIL = "customer@example.com";

  @Mock
  private UserAccountRepository accounts;

  @Mock
  private AccountEmailDispatcher emailDispatcher;

  private ResendEmailVerificationService service;

  @BeforeEach
  void setUp() {
    service = new ResendEmailVerificationService(accounts, emailDispatcher);
  }

  @Test
  void shouldIgnoreUnknownEmail() {
    when(accounts.findByEmailForUpdate(EMAIL))
      .thenReturn(Optional.empty());

    service.resend(EMAIL, "pl");

    verifyNoInteractions(emailDispatcher);
  }

  @Test
  void shouldIgnoreVerifiedAccount() {
    var account = pendingAccount();
    account.verifyEmail();

    assertNoEmailRequested(account);
  }

  @Test
  void shouldIgnoreDisabledAccount() {
    var account = pendingAccount();
    account.disable();

    assertNoEmailRequested(account);
  }

  @Test
  void shouldIgnoreAdministratorAccount() {
    assertNoEmailRequested(new UserAccount(
      EMAIL,
      "{noop}unused-test-password",
      UserRole.ADMIN
    ));
  }

  @Test
  void shouldNormalizeEmailAndRequestVerification() {
    var account = pendingAccount();

    when(accounts.findByEmailForUpdate(EMAIL))
      .thenReturn(Optional.of(account));

    service.resend("  Customer@Example.com  ", "pl");

    verify(emailDispatcher)
      .dispatch(account, AccountEmailType.EMAIL_VERIFICATION, "pl");
  }

  private void assertNoEmailRequested(UserAccount account) {
    when(accounts.findByEmailForUpdate(EMAIL))
      .thenReturn(Optional.of(account));

    service.resend(EMAIL, "pl");

    verifyNoInteractions(emailDispatcher);
  }

  private UserAccount pendingAccount() {
    var account = new UserAccount(
      EMAIL,
      "{noop}unused-test-password",
      UserRole.CUSTOMER
    );
    account.requireEmailVerification();
    return account;
  }
}
