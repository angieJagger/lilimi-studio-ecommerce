package pl.lilimi.security.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataAccessResourceFailureException;

import pl.lilimi.security.persistence.RateLimitRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RequestRateLimiterTest {

  private static final Instant NOW =
    Instant.parse("2026-10-25T12:00:00Z");
  private static final Duration WINDOW = Duration.ofMinutes(5);
  private static final Instant EXPIRY = NOW.plus(WINDOW);
  private static final String SCOPE = "account";
  private static final String IDENTIFIER = "customer@example.com";
  private static final int LIMIT = 5;

  @Mock
  private RateLimitRepository repository;

  private RequestRateLimiter limiter;

  @BeforeEach
  void setUp() {
    limiter = new RequestRateLimiter(
      repository,
      Clock.fixed(NOW, ZoneOffset.UTC)
    );
  }

  @Test
  void shouldReturnAcceptedReservationWithoutReleasingIt() {
    givenReservation(EXPIRY, 0);

    var reservation = reserve();

    assertThat(reservation)
      .isInstanceOf(RequestRateLimiter.Accepted.class);

    verify(repository, never()).release(anyString(), any());
  }

  @Test
  void shouldReturnRejectedReservationWithRetryDelay() {
    givenReservation(NOW.plusSeconds(120), 120);

    var reservation = reserve();

    assertThat(reservation)
      .isEqualTo(new RequestRateLimiter.Rejected(120));

    verify(repository, never()).release(anyString(), any());
  }

  @Test
  void shouldReleaseUsingOriginalKeyAndDatabaseWindowExpiry() {
    Instant originalExpiry = NOW.plusSeconds(90);

    givenReservation(originalExpiry, 0);

    var reservation = acceptedReservation();

    var key = ArgumentCaptor.forClass(String.class);

    verify(repository).reserveWithDetails(
      key.capture(),
      eq(LIMIT),
      eq(NOW),
      eq(EXPIRY)
    );

    reservation.release();

    assertThat(key.getValue()).hasSize(64);

    verify(repository).release(key.getValue(), originalExpiry);
  }

  @Test
  void shouldReleaseReservationOnlyOnce() {
    givenReservation(EXPIRY, 0);

    var reservation = acceptedReservation();

    reservation.release();
    reservation.release();
    reservation.release();

    verify(repository).release(anyString(), eq(EXPIRY));
  }

  @Test
  void shouldReleaseReservationOnlyOnceUnderConcurrentCalls()
    throws Exception {

    givenReservation(EXPIRY, 0);

    var reservation = acceptedReservation();
    var barrier = new CyclicBarrier(2);

    Callable<Void> release = () -> {
      barrier.await(10, TimeUnit.SECONDS);
      reservation.release();
      return null;
    };

    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var first = executor.submit(release);
      var second = executor.submit(release);

      first.get(20, TimeUnit.SECONDS);
      second.get(20, TimeUnit.SECONDS);
    }

    verify(repository).release(anyString(), eq(EXPIRY));
  }

  @Test
  void shouldRejectInvalidPolicyBeforeAccessingRepository() {
    assertThatThrownBy(() ->
      limiter.reserveReleasable(SCOPE, IDENTIFIER, 0, WINDOW)
    ).isInstanceOf(IllegalArgumentException.class);

    verifyNoInteractions(repository);
  }

  @Test
  void shouldRejectNonPositiveRetryDelay() {
    assertThatThrownBy(() ->
      new RequestRateLimiter.Rejected(0)
    ).isInstanceOf(IllegalArgumentException.class);

    assertThatThrownBy(() ->
      new RequestRateLimiter.Rejected(-1)
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldPropagateReleaseFailureWithoutRetryingReservation() {
    givenReservation(EXPIRY, 0);

    var reservation = acceptedReservation();

    var failure = new DataAccessResourceFailureException(
      "Test-only storage failure"
    );

    doThrow(failure)
      .when(repository)
      .release(anyString(), eq(EXPIRY));

    assertThatThrownBy(reservation::release)
      .isSameAs(failure);

    assertThatNoException()
      .isThrownBy(reservation::release);

    verify(repository).release(anyString(), eq(EXPIRY));
  }

  private RequestRateLimiter.Reservation reserve() {
    return limiter.reserveReleasable(
      SCOPE,
      IDENTIFIER,
      LIMIT,
      WINDOW
    );
  }

  private RequestRateLimiter.Accepted acceptedReservation() {
    var reservation = reserve();

    assertThat(reservation)
      .isInstanceOf(RequestRateLimiter.Accepted.class);

    return (RequestRateLimiter.Accepted) reservation;
  }

  private void givenReservation(Instant expiry, long retryAfterSeconds) {
    when(repository.reserveWithDetails(
      anyString(),
      eq(LIMIT),
      eq(NOW),
      eq(EXPIRY)
    )).thenReturn(
      new RateLimitRepository.Reservation(expiry, retryAfterSeconds)
    );
  }
}
