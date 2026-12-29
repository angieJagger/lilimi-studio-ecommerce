package pl.lilimi.payment.stripe;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;

import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.domain.PaymentAttemptStatus;
import pl.lilimi.payment.domain.PaymentMethodLookupPolicy;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentMethodLookupListenerTest {

  private static final Instant NOW =
    Instant.parse("2026-12-18T10:00:00Z");

  @Mock
  private PaymentMethodLookupWorker worker;

  @Mock
  private PaymentAttemptRepository attempts;

  @Mock
  private TaskScheduler scheduler;

  private PaymentMethodLookupListener listener;

  @BeforeEach
  void setUp() {
    var clock = Clock.fixed(NOW, ZoneOffset.UTC);

    listener = new PaymentMethodLookupListener(
      worker,
      attempts,
      scheduler,
      clock
    );
  }

  @Test
  void shouldScheduleUnfinishedLookupAfterRestart() {
    var attempt = unfinishedAttempt(null);

    when(attempts.findUnfinishedPaymentMethodLookups(
      PaymentAttemptStatus.SUCCEEDED,
      PaymentMethodLookupPolicy.MAX_ATTEMPTS
    )).thenReturn(List.of(attempt));

    listener.recoverAfterRestart();

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW)
    );

    verifyNoInteractions(worker);
  }

  @Test
  void shouldRespectStoredRetryTimeAfterRestart() {
    var retryAt = NOW.plusSeconds(300);
    var attempt = unfinishedAttempt(retryAt);

    when(attempts.findUnfinishedPaymentMethodLookups(
      PaymentAttemptStatus.SUCCEEDED,
      PaymentMethodLookupPolicy.MAX_ATTEMPTS
    )).thenReturn(List.of(attempt));

    listener.recoverAfterRestart();

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(retryAt)
    );

    verifyNoInteractions(worker);
  }

  @Test
  void shouldNotScheduleDuplicateLookup() {
    var event = new PaymentMethodLookupRequested(
      UUID.randomUUID()
    );

    listener.onPaymentConfirmed(event);
    listener.onPaymentConfirmed(event);

    verify(scheduler, times(1)).schedule(
      any(Runnable.class),
      eq(NOW)
    );

    verifyNoMoreInteractions(scheduler);
    verifyNoInteractions(worker);
  }

  @Test
  void shouldScheduleRetryAfterTemporaryFailure() {
    var attemptId = UUID.randomUUID();
    var retryAt = NOW.plusSeconds(300);

    var updated = givenLookupResult(attemptId);

    when(updated.getPaymentMethodLookupNextAt())
      .thenReturn(retryAt);

    var task = captureScheduledTask(attemptId);

    task.run();

    verify(worker).processAttempt(attemptId);

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(retryAt)
    );

    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldNotScheduleRetryAfterPermanentFailure() {
    var attemptId = UUID.randomUUID();

    var updated = givenLookupResult(attemptId);

    when(updated.isPaymentMethodLookupPermanentlyFailed())
      .thenReturn(true);

    var task = captureScheduledTask(attemptId);

    task.run();

    verify(worker).processAttempt(attemptId);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldNotScheduleRetryAfterSuccessfulLookup() {
    var attemptId = UUID.randomUUID();

    var updated = givenLookupResult(attemptId);

    when(updated.getPaymentMethodType())
      .thenReturn("card");

    var task = captureScheduledTask(attemptId);

    task.run();

    verify(worker).processAttempt(attemptId);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldDelayRetryWhenLookupResultWasNotSaved() {
    var attemptId = UUID.randomUUID();

    givenLookupResult(attemptId);

    var task = captureScheduledTask(attemptId);

    task.run();

    verify(worker).processAttempt(attemptId);

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    );

    verifyNoMoreInteractions(scheduler);
  }

  private PaymentAttempt givenLookupResult(UUID attemptId) {
    var initial = mock(PaymentAttempt.class);
    var updated = mock(PaymentAttempt.class);

    when(initial.getStatus())
      .thenReturn(PaymentAttemptStatus.SUCCEEDED);

    when(updated.getStatus())
      .thenReturn(PaymentAttemptStatus.SUCCEEDED);

    when(attempts.findById(attemptId))
      .thenReturn(Optional.of(initial))
      .thenReturn(Optional.of(updated));

    return updated;
  }

  private Runnable captureScheduledTask(UUID attemptId) {
    var captor = ArgumentCaptor.forClass(Runnable.class);

    listener.onPaymentConfirmed(
      new PaymentMethodLookupRequested(attemptId)
    );

    verify(scheduler).schedule(
      captor.capture(),
      eq(NOW)
    );

    return captor.getValue();
  }

  private PaymentAttempt unfinishedAttempt(Instant retryAt) {
    var attempt = mock(PaymentAttempt.class);

    when(attempt.getId()).thenReturn(UUID.randomUUID());
    when(attempt.getPaymentMethodLookupNextAt())
      .thenReturn(retryAt);

    return attempt;
  }
}
