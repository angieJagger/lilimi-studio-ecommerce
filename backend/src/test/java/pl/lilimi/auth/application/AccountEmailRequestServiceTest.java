package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.persistence.AccountEmailRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountEmailRequestServiceTest {

  private static final UUID ACCOUNT_ID = UUID.randomUUID();
  private static final UUID EMAIL_ID = UUID.randomUUID();

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Clock CLOCK =
    Clock.fixed(NOW, ZoneOffset.UTC);

  @Mock
  private AccountEmailRepository queue;

  @Mock
  private AccountEmailRateLimiter rateLimiter;

  @Mock
  private UserAccount account;

  private AccountEmailRequestService service;

  @BeforeEach
  void setUp() {
    service = new AccountEmailRequestService(
      queue,
      rateLimiter,
      CLOCK
    );
  }

  @ParameterizedTest
  @CsvSource({
    "PASSWORD_RESET, pl, pl, 1800",
    "PASSWORD_RESET, en, en, 1800",
    "EMAIL_VERIFICATION, pl, pl, 86400",
    "EMAIL_VERIFICATION, en, en, 86400",
    "EMAIL_VERIFICATION, de, en, 86400",
    "PASSWORD_RESET, , en, 1800"
  })
  void shouldEnqueueAllowedRequestWithExpectedLanguageAndExpiry(
    AccountEmailType type,
    String language,
    String expectedLanguage,
    long validitySeconds
  ) {
    when(account.getId()).thenReturn(ACCOUNT_ID);
    when(rateLimiter.isAllowed(ACCOUNT_ID, type, NOW))
      .thenReturn(true);

    when(queue.enqueue(
      account,
      type,
      expectedLanguage,
      NOW,
      NOW.plusSeconds(validitySeconds)
    )).thenReturn(EMAIL_ID);

    var result = service.create(account, type, language);

    assertThat(result).contains(EMAIL_ID);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldNotEnqueueRateLimitedRequest(AccountEmailType type) {
    when(account.getId()).thenReturn(ACCOUNT_ID);
    when(rateLimiter.isAllowed(ACCOUNT_ID, type, NOW))
      .thenReturn(false);

    var result = service.create(account, type, "pl");

    assertThat(result).isEmpty();
    verifyNoInteractions(queue);
  }

  @Test
  void shouldRejectMissingAccount() {
    assertThatNullPointerException()
      .isThrownBy(() -> service.create(
        null,
        AccountEmailType.PASSWORD_RESET,
        "pl"
      ))
      .withMessage("Account is required");

    verifyNoInteractions(rateLimiter, queue);
  }

  @Test
  void shouldRejectMissingEmailType() {
    assertThatNullPointerException()
      .isThrownBy(() -> service.create(account, null, "pl"))
      .withMessage("Email type is required");

    verifyNoInteractions(rateLimiter, queue);
  }
}
