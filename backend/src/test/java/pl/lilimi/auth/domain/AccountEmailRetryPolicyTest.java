package pl.lilimi.auth.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountEmailRetryPolicyTest {

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Instant EXPIRES_AT =
    NOW.plusSeconds(86400);

  @ParameterizedTest
  @CsvSource({
    "1, 30",
    "2, 60",
    "3, 120",
    "4, 300",
    "5, 900",
    "6, 3600",
    "7, 14400"
  })
  void shouldScheduleNextAttemptAfterExpectedDelay(
    int attempts,
    long delayInSeconds
  ) {
    var result = AccountEmailRetryPolicy.nextAttemptAt(
      attempts,
      NOW,
      EXPIRES_AT
    );

    assertThat(result).contains(NOW.plusSeconds(delayInSeconds));
  }

  @ParameterizedTest
  @ValueSource(ints = {8, 9, 100})
  void shouldNotScheduleAnotherAttemptAfterLimit(int attempts) {
    assertThat(AccountEmailRetryPolicy.nextAttemptAt(
      attempts,
      NOW,
      EXPIRES_AT
    )).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void shouldRejectInvalidAttemptCount(int attempts) {
    assertThatThrownBy(() ->
      AccountEmailRetryPolicy.nextAttemptAt(
        attempts,
        NOW,
        EXPIRES_AT
      )
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldNotScheduleAttemptAfterExpiration() {
    assertThat(AccountEmailRetryPolicy.nextAttemptAt(
      1,
      NOW,
      NOW.plusSeconds(29)
    )).isEmpty();
  }

  @Test
  void shouldNotScheduleAttemptExactlyAtExpiration() {
    assertThat(AccountEmailRetryPolicy.nextAttemptAt(
      1,
      NOW,
      NOW.plusSeconds(30)
    )).isEmpty();
  }

  @Test
  void shouldScheduleAttemptBeforeExpiration() {
    assertThat(AccountEmailRetryPolicy.nextAttemptAt(
      1,
      NOW,
      NOW.plusSeconds(31)
    )).contains(NOW.plusSeconds(30));
  }

  @Test
  void shouldNotScheduleAttemptForExpiredRequest() {
    assertThat(AccountEmailRetryPolicy.nextAttemptAt(
      1,
      NOW,
      NOW.minusSeconds(1)
    )).isEmpty();
  }

  @Test
  void shouldRejectMissingCurrentTime() {
    assertThatThrownBy(() ->
      AccountEmailRetryPolicy.nextAttemptAt(1, null, EXPIRES_AT)
    ).isInstanceOf(NullPointerException.class);
  }

  @Test
  void shouldRejectMissingExpirationTime() {
    assertThatThrownBy(() ->
      AccountEmailRetryPolicy.nextAttemptAt(1, NOW, null)
    ).isInstanceOf(NullPointerException.class);
  }


  @Test
  void shouldStopRetryingWhenNextDelayExceedsPasswordResetValidity() {
    assertThat(AccountEmailRetryPolicy.nextAttemptAt(
      6,
      NOW,
      NOW.plusSeconds(1800)
    )).isEmpty();
  }
}
