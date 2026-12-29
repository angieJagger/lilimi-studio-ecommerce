package pl.lilimi.inquiry.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InquiryConfirmationRetryPolicyTest {

  private static final Instant NOW =
    Instant.parse("2026-12-18T10:00:00Z");

  @ParameterizedTest
  @CsvSource({
    "1, 1",
    "2, 5",
    "3, 15",
    "4, 60"
  })
  void shouldScheduleNextAttemptAfterExpectedDelay(
    int attempts,
    long delayInMinutes
  ) {
    var result = InquiryConfirmationRetryPolicy.nextAttemptAt(
      attempts,
      NOW
    );

    assertThat(result)
      .contains(NOW.plus(Duration.ofMinutes(delayInMinutes)));
  }

  @ParameterizedTest
  @ValueSource(ints = {5, 6, 100})
  void shouldNotScheduleAnotherAttemptAfterLimit(int attempts) {
    assertThat(
      InquiryConfirmationRetryPolicy.nextAttemptAt(attempts, NOW)
    ).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void shouldRejectInvalidAttemptCount(int attempts) {
    assertThatThrownBy(() ->
      InquiryConfirmationRetryPolicy.nextAttemptAt(attempts, NOW)
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRejectMissingCurrentTime() {
    assertThatThrownBy(() ->
      InquiryConfirmationRetryPolicy.nextAttemptAt(1, null)
    ).isInstanceOf(NullPointerException.class);
  }
}
