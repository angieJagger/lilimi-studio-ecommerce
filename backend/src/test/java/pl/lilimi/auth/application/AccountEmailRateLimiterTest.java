package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.persistence.AccountEmailRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountEmailRateLimiterTest {

  private static final UUID ACCOUNT_ID = UUID.randomUUID();

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Instant ONE_MINUTE_AGO =
    NOW.minus(1, ChronoUnit.MINUTES);

  private static final Instant ONE_DAY_AGO =
    NOW.minus(24, ChronoUnit.HOURS);

  @Mock
  private AccountEmailRepository queue;

  private AccountEmailRateLimiter limiter;

  @BeforeEach
  void setUp() {
    limiter = new AccountEmailRateLimiter(queue);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldAllowRequestBelowDailyLimit(AccountEmailType type) {
    when(queue.countRequestedAfter(
      ACCOUNT_ID, type, ONE_MINUTE_AGO
    )).thenReturn(0L);

    when(queue.countRequestedAfter(
      ACCOUNT_ID, type, ONE_DAY_AGO
    )).thenReturn(4L);

    assertThat(limiter.isAllowed(ACCOUNT_ID, type, NOW))
      .isTrue();
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldRejectRequestAtDailyLimit(AccountEmailType type) {
    when(queue.countRequestedAfter(
      ACCOUNT_ID, type, ONE_MINUTE_AGO
    )).thenReturn(0L);

    when(queue.countRequestedAfter(
      ACCOUNT_ID, type, ONE_DAY_AGO
    )).thenReturn(5L);

    assertThat(limiter.isAllowed(ACCOUNT_ID, type, NOW))
      .isFalse();
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldRejectRequestDuringCooldown(AccountEmailType type) {
    when(queue.countRequestedAfter(
      ACCOUNT_ID, type, ONE_MINUTE_AGO
    )).thenReturn(1L);

    assertThat(limiter.isAllowed(ACCOUNT_ID, type, NOW))
      .isFalse();

    verify(queue, never()).countRequestedAfter(
      ACCOUNT_ID, type, ONE_DAY_AGO
    );
  }
}
