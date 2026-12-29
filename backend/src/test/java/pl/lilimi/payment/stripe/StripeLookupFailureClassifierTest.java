package pl.lilimi.payment.stripe;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.RateLimitException;
import com.stripe.exception.StripeException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

class StripeLookupFailureClassifierTest {

  @ParameterizedTest
  @ValueSource(ints = {400, 404})
  void shouldClassifyPermanentFailures(int statusCode) {
    var exception = Mockito.mock(StripeException.class);

    Mockito.when(exception.getStatusCode())
      .thenReturn(statusCode);

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isTrue();
  }

  @ParameterizedTest
  @ValueSource(ints = {401, 403})
  void shouldAllowRetryAfterAuthenticationOrPermissionFailure(int statusCode) {
    var exception = Mockito.mock(StripeException.class);

    Mockito.when(exception.getStatusCode())
      .thenReturn(statusCode);

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isFalse();
  }

  @ParameterizedTest
  @ValueSource(ints = {408, 429, 500, 502, 503, 504})
  void shouldAllowRetryForTransientFailures(int statusCode) {
    var exception = Mockito.mock(StripeException.class);

    Mockito.when(exception.getStatusCode())
      .thenReturn(statusCode);

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isFalse();
  }

  @Test
  void shouldAllowRetryForConnectionFailure() {
    var exception = Mockito.mock(ApiConnectionException.class);

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isFalse();
  }

  @Test
  void shouldAllowRetryForRateLimitFailure() {
    var exception = Mockito.mock(RateLimitException.class);

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isFalse();
  }

  @Test
  void shouldAllowRetryWhenStatusCodeIsMissing() {
    var exception = Mockito.mock(StripeException.class);

    Mockito.when(exception.getStatusCode()).thenReturn(null);

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isFalse();
  }

  @Test
  void shouldAllowRetryForUnexpectedRuntimeException() {
    var exception = new IllegalStateException();

    assertThat(StripeLookupFailureClassifier.isPermanent(exception))
      .isFalse();
  }
}
