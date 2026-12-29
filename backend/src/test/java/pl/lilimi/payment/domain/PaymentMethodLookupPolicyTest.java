package pl.lilimi.payment.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentMethodLookupPolicyTest {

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
    int failureCount,
    long delayInMinutes
  ) {
    var result = PaymentMethodLookupPolicy.nextAttemptAt(
      failureCount,
      NOW
    );

    assertThat(result)
      .contains(NOW.plus(Duration.ofMinutes(delayInMinutes)));
  }

  @ParameterizedTest
  @ValueSource(ints = {5, 6, 100})
  void shouldNotScheduleAnotherAttemptAfterLimit(
    int failureCount
  ) {
    assertThat(
      PaymentMethodLookupPolicy.nextAttemptAt(failureCount, NOW)
    ).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void shouldRejectInvalidFailureCount(int failureCount) {
    assertThatThrownBy(() ->
      PaymentMethodLookupPolicy.nextAttemptAt(failureCount, NOW)
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldAllowLookupForConfirmedPayment() {
    var attempt = confirmedAttempt();

    assertThat(PaymentMethodLookupPolicy.canLookup(attempt))
      .isTrue();
  }

  @Test
  void shouldRejectLookupForUnconfirmedPayment() {
    var attempt = newAttempt();

    assertThat(PaymentMethodLookupPolicy.canLookup(attempt))
      .isFalse();
  }

  @Test
  void shouldRejectLookupWhenPaymentMethodIsKnown() {
    var attempt = confirmedAttempt();

    attempt.recordPaymentMethodType("card");

    assertThat(PaymentMethodLookupPolicy.canLookup(attempt))
      .isFalse();
  }

  @Test
  void shouldClearRetryTimeAfterSuccessfulLookup() {
    var attempt = confirmedAttempt();

    attempt.recordPaymentMethodLookupFailure(NOW);

    assertThat(attempt.getPaymentMethodLookupNextAt())
      .isNotNull();

    attempt.recordPaymentMethodType("card");

    assertThat(attempt.getPaymentMethodLookupNextAt())
      .isNull();

    assertThat(attempt.getPaymentMethodLookupAttempts())
      .isEqualTo(1);

    assertThat(PaymentMethodLookupPolicy.canLookup(attempt))
      .isFalse();
  }

  @Test
  void shouldAllowLookupUntilRetryLimitIsReached() {
    var attempt = confirmedAttempt();

    for (int i = 0; i < 4; i++) {
      attempt.recordPaymentMethodLookupFailure(NOW);
    }

    assertThat(PaymentMethodLookupPolicy.canLookup(attempt))
      .isTrue();

    attempt.recordPaymentMethodLookupFailure(NOW);

    assertThat(PaymentMethodLookupPolicy.canLookup(attempt))
      .isFalse();
  }

  private PaymentAttempt newAttempt() {
    return new PaymentAttempt(
      UUID.randomUUID(),
      UUID.randomUUID(),
      4100,
      "PLN",
      false,
      NOW.minusSeconds(60)
    );
  }

  private PaymentAttempt confirmedAttempt() {
    var attempt = newAttempt();

    attempt.attachCheckoutSession(
      "cs_test_example",
      NOW.plusSeconds(1800)
    );

    attempt.confirmPayment(
      "cs_test_example",
      "pi_example",
      4100,
      "PLN",
      false,
      NOW
    );

    return attempt;
  }
}
