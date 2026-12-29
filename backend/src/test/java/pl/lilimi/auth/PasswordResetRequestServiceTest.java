package pl.lilimi.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.lilimi.auth.application.AccountEmailDispatcher;
import pl.lilimi.auth.application.PasswordResetRequestService;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.util.Optional;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetRequestServiceTest {

  private static final String EMAIL = "customer@example.com";

  @Mock
  private UserAccountRepository accounts;

  @Mock
  private AccountEmailDispatcher emailDispatcher;

  private PasswordResetRequestService service;

  @BeforeEach
  void setUp() {
    service = new PasswordResetRequestService(accounts, emailDispatcher);
  }

  @Test
  void shouldIgnoreUnknownEmail() {
    when(accounts.findByEmailForUpdate(EMAIL))
      .thenReturn(Optional.empty());

    service.requestReset(EMAIL, "pl");

    verifyNoInteractions(emailDispatcher);
  }

  @Test
  void shouldIgnoreUnverifiedAccount() {
    var account = account(UserRole.CUSTOMER);
    account.requireEmailVerification();

    assertNoEmailRequested(account);
  }

  @Test
  void shouldIgnoreDisabledAccount() {
    var account = account(UserRole.CUSTOMER);
    account.disable();

    assertNoEmailRequested(account);
  }

  @Test
  void shouldIgnoreAdministratorAccount() {
    assertNoEmailRequested(account(UserRole.ADMIN));
  }

  @Test
  void shouldNormalizeEmailAndRequestPasswordReset() {
    var account = account(UserRole.CUSTOMER);

    when(accounts.findByEmailForUpdate(EMAIL))
      .thenReturn(Optional.of(account));

    service.requestReset("  Customer@Example.com  ", "pl");

    verify(emailDispatcher)
      .dispatch(account, AccountEmailType.PASSWORD_RESET, "pl");
  }

  private void assertNoEmailRequested(UserAccount account) {
    when(accounts.findByEmailForUpdate(EMAIL))
      .thenReturn(Optional.of(account));

    service.requestReset(EMAIL, "pl");

    verifyNoInteractions(emailDispatcher);
  }

  private UserAccount account(UserRole role) {
    return new UserAccount(EMAIL, "{noop}unused-test-password", role);
  }
}
