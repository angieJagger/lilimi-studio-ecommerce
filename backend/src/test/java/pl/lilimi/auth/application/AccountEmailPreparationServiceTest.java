package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountEmailPreparationServiceTest {

  private static final UUID EMAIL_ID = UUID.randomUUID();
  private static final UUID ACCOUNT_ID = UUID.randomUUID();
  private static final UUID CLAIM_TOKEN = UUID.randomUUID();

  private static final String EMAIL = "customer@example.com";
  private static final String RAW_TOKEN = "a".repeat(43);

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Instant EXPIRES_AT =
    NOW.plusSeconds(1800);

  @Mock
  private AccountEmailRepository queue;

  @Mock
  private UserAccountRepository accounts;

  @Mock
  private PasswordResetService passwordResetService;

  @Mock
  private EmailVerificationService verificationService;

  @Mock
  private Clock clock;

  private AccountEmailPreparationService service;

  @BeforeEach
  void setUp() {
    service = new AccountEmailPreparationService(
      queue,
      accounts,
      passwordResetService,
      verificationService,
      clock
    );
  }

  @Test
  void shouldPreparePasswordResetEmail() {
    var account = customer();
    var claim = claim(AccountEmailType.PASSWORD_RESET);

    givenClaimedEmail(claim, account);

    when(passwordResetService.issueToken(ACCOUNT_ID))
      .thenReturn(RAW_TOKEN);

    var result = service.prepare(EMAIL_ID).orElseThrow();

    assertThat(result.claim()).isEqualTo(claim);
    assertThat(result.email()).isEqualTo(EMAIL);
    assertThat(result.rawToken()).isEqualTo(RAW_TOKEN);

    verify(queue, never()).cancelObsolete(claim);
    verifyNoInteractions(verificationService);
  }

  @Test
  void shouldPrepareEmailVerification() {
    var account = customer();
    account.requireEmailVerification();

    var claim = claim(AccountEmailType.EMAIL_VERIFICATION);

    givenClaimedEmail(claim, account);

    when(verificationService.issueToken(ACCOUNT_ID))
      .thenReturn(RAW_TOKEN);

    var result = service.prepare(EMAIL_ID).orElseThrow();

    assertThat(result.claim()).isEqualTo(claim);
    assertThat(result.email()).isEqualTo(EMAIL);
    assertThat(result.rawToken()).isEqualTo(RAW_TOKEN);

    verify(queue, never()).cancelObsolete(claim);
    verifyNoInteractions(passwordResetService);
  }

  @Test
  void shouldSkipEmailWhenClaimIsUnavailable() {
    when(clock.instant()).thenReturn(NOW);

    when(queue.claim(EMAIL_ID, NOW))
      .thenReturn(Optional.empty());

    assertThat(service.prepare(EMAIL_ID)).isEmpty();

    verifyNoInteractions(
      accounts,
      passwordResetService,
      verificationService
    );
  }

  @Test
  void shouldCancelEmailWhenAccountDoesNotExist() {
    var claim = claim(AccountEmailType.PASSWORD_RESET);

    when(clock.instant()).thenReturn(NOW);

    when(queue.claim(EMAIL_ID, NOW))
      .thenReturn(Optional.of(claim));

    when(accounts.findByIdForUpdate(ACCOUNT_ID))
      .thenReturn(Optional.empty());

    assertCancelledWithoutToken(claim);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldCancelEmailAfterCredentialsChange(
    AccountEmailType type
  ) {
    var account = eligibleCustomer(type);
    var claim = claim(type);

    account.changePasswordHash("updated-password-hash");

    givenClaimedEmail(claim, account);

    assertCancelledWithoutToken(claim);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldCancelEmailForDisabledAccount(
    AccountEmailType type
  ) {
    var account = eligibleCustomer(type);
    var claim = claim(type);

    account.disable();

    givenClaimedEmail(claim, account);

    assertCancelledWithoutToken(claim);
  }

  @Test
  void shouldCancelVerificationForAlreadyVerifiedAccount() {
    var account = customer();
    account.requireEmailVerification();
    account.verifyEmail();

    var claim = claim(AccountEmailType.EMAIL_VERIFICATION);

    givenClaimedEmail(claim, account);

    assertCancelledWithoutToken(claim);
  }

  @Test
  void shouldCancelPasswordResetForUnverifiedAccount() {
    var account = customer();
    account.requireEmailVerification();

    var claim = claim(AccountEmailType.PASSWORD_RESET);

    givenClaimedEmail(claim, account);

    assertCancelledWithoutToken(claim);
  }

  @Test
  void shouldCancelRequestThatExpiresWhileWaitingForAccountLock() {
    var account = customer();
    var claim = claim(AccountEmailType.PASSWORD_RESET);

    when(clock.instant()).thenReturn(NOW, EXPIRES_AT);

    when(queue.claim(EMAIL_ID, NOW))
      .thenReturn(Optional.of(claim));

    when(accounts.findByIdForUpdate(ACCOUNT_ID))
      .thenReturn(Optional.of(account));

    assertCancelledWithoutToken(claim);
  }

  @Test
  void shouldRedactSensitiveDataFromPreparedEmailToString() {
    var claim = claim(AccountEmailType.PASSWORD_RESET);

    var prepared = new AccountEmailPreparationService.PreparedEmail(
      claim,
      EMAIL,
      RAW_TOKEN
    );

    assertThat(prepared.toString())
      .doesNotContain(EMAIL)
      .doesNotContain(RAW_TOKEN)
      .doesNotContain(CLAIM_TOKEN.toString())
      .doesNotContain(ACCOUNT_ID.toString());
  }

  @Test
  void shouldPreserveClaimAndCauseWhenTokenPersistenceFails() {
    var account = customer();
    var claim = claim(AccountEmailType.PASSWORD_RESET);

    givenClaimedEmail(claim, account);

    when(passwordResetService.issueToken(ACCOUNT_ID))
      .thenReturn(RAW_TOKEN);

    var failure = new IllegalStateException(
      "Token persistence failed"
    );

    doThrow(failure).when(accounts).flush();

    assertThatThrownBy(() -> service.prepare(EMAIL_ID))
      .isInstanceOfSatisfying(
        AccountEmailPreparationException.class,
        exception -> {
          assertThat(exception.claim()).isEqualTo(claim);
          assertThat(exception.getCause()).isSameAs(failure);
        }
      );

    verify(queue, never()).cancelObsolete(claim);
  }

  private void givenClaimedEmail(
    Claim claim,
    UserAccount account
  ) {
    when(clock.instant()).thenReturn(NOW);

    when(queue.claim(EMAIL_ID, NOW))
      .thenReturn(Optional.of(claim));

    when(accounts.findByIdForUpdate(ACCOUNT_ID))
      .thenReturn(Optional.of(account));
  }

  private void assertCancelledWithoutToken(Claim claim) {
    assertThat(service.prepare(EMAIL_ID)).isEmpty();

    verify(queue).cancelObsolete(claim);

    verifyNoInteractions(
      passwordResetService,
      verificationService
    );
  }

  private Claim claim(AccountEmailType type) {
    return new Claim(
      EMAIL_ID,
      ACCOUNT_ID,
      type,
      "pl",
      0L,
      CLAIM_TOKEN,
      1,
      EXPIRES_AT
    );
  }

  private UserAccount eligibleCustomer(AccountEmailType type) {
    var account = customer();

    if (type == AccountEmailType.EMAIL_VERIFICATION) {
      account.requireEmailVerification();
    }

    return account;
  }

  private UserAccount customer() {
    var account = new UserAccount(
      EMAIL,
      "test-password-hash",
      UserRole.CUSTOMER
    );

    ReflectionTestUtils.setField(account, "id", ACCOUNT_ID);

    return account;
  }
}
