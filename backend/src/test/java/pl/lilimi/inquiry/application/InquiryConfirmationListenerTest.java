package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.CannotCreateTransactionException;

import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository.ScheduledConfirmation;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InquiryConfirmationListenerTest {

  private static final Instant NOW =
    Instant.parse("2026-12-21T10:00:00Z");

  private static final Clock CLOCK =
    Clock.fixed(NOW, ZoneOffset.UTC);

  private final UUID inquiryId = UUID.randomUUID();

  private final InquiryConfirmationRequested event =
    new InquiryConfirmationRequested(inquiryId);

  @Mock
  private InquiryConfirmationEmailProcessor processor;

  @Mock
  private InquiryConfirmationEmailRepository queue;

  @Mock
  private TaskScheduler scheduler;

  private InquiryConfirmationListener listener;

  @BeforeEach
  void setUp() {
    listener = new InquiryConfirmationListener(
      processor,
      queue,
      scheduler,
      CLOCK
    );
  }

  @Test
  void shouldScheduleConfirmationImmediately() {
    listener.onConfirmationRequested(event);

    verify(scheduler).schedule(any(Runnable.class), eq(NOW));
    verifyNoInteractions(processor, queue);
  }

  @Test
  void shouldPreventDuplicateScheduling() {
    listener.onConfirmationRequested(event);
    listener.onConfirmationRequested(event);

    verify(scheduler).schedule(any(Runnable.class), eq(NOW));
  }

  @Test
  void shouldStopSchedulingWhenConfirmationIsFinished() {
    when(queue.findNextRunAt(inquiryId))
      .thenReturn(Optional.empty());

    executeScheduledTask();

    verify(processor).process(inquiryId);
    verify(queue).findNextRunAt(inquiryId);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldScheduleNextAttemptAtTimeStoredInDatabase() {
    var nextRun = NOW.plusSeconds(300);

    when(queue.findNextRunAt(inquiryId))
      .thenReturn(Optional.of(nextRun));

    executeScheduledTask();

    verify(processor).process(inquiryId);
    verify(scheduler).schedule(any(Runnable.class), eq(nextRun));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldPreventImmediateRetryLoop() {
    when(queue.findNextRunAt(inquiryId))
      .thenReturn(Optional.of(NOW));

    executeScheduledTask();

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    );
  }

  @Test
  void shouldScheduleRecoveryAfterProcessingFailure() {
    doThrow(new IllegalStateException("Processing interrupted"))
      .when(processor).process(inquiryId);

    executeScheduledTask();

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    );
  }

  @Test
  void shouldScheduleRecoveryWhenDatabaseLookupFails() {
    when(queue.findNextRunAt(inquiryId))
      .thenThrow(new IllegalStateException("Database unavailable"));

    executeScheduledTask();

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    );
  }

  @Test
  void shouldReleaseRegistrationWhenSchedulerRejectsTask() {
    when(scheduler.schedule(any(Runnable.class), eq(NOW)))
      .thenThrow(new RejectedExecutionException("Scheduler unavailable"));

    listener.onConfirmationRequested(event);
    listener.onConfirmationRequested(event);

    verify(scheduler, times(2))
      .schedule(any(Runnable.class), eq(NOW));

    verifyNoInteractions(processor, queue);
  }

  @Test
  void shouldRecoverUnfinishedConfirmationsAfterRestart() {
    var secondInquiryId = UUID.randomUUID();
    var overdue = NOW.minusSeconds(60);
    var future = NOW.plusSeconds(300);

    when(queue.findUnfinishedConfirmations()).thenReturn(List.of(
      new ScheduledConfirmation(inquiryId, overdue),
      new ScheduledConfirmation(secondInquiryId, future)
    ));

    listener.recoverAfterRestart();

    verify(scheduler).schedule(any(Runnable.class), eq(overdue));
    verify(scheduler).schedule(any(Runnable.class), eq(future));

    verifyNoMoreInteractions(scheduler);
    verifyNoInteractions(processor);
  }

  @Test
  void shouldNotScheduleAnythingWhenRecoveryQueueIsEmpty() {
    when(queue.findUnfinishedConfirmations()).thenReturn(List.of());

    listener.recoverAfterRestart();

    verify(queue).findUnfinishedConfirmations();
    verifyNoInteractions(scheduler, processor);
  }

  @Test
  void shouldNotDuplicateAlreadyScheduledConfirmationDuringRecovery() {
    when(queue.findUnfinishedConfirmations()).thenReturn(List.of(
      new ScheduledConfirmation(inquiryId, NOW)
    ));

    listener.onConfirmationRequested(event);
    listener.recoverAfterRestart();

    verify(scheduler).schedule(any(Runnable.class), eq(NOW));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldRecoverConfirmationsWhenDatabaseBecomesAvailable() {
    var nextRun = NOW.plusSeconds(300);

    when(queue.findUnfinishedConfirmations())
      .thenThrow(new DataAccessResourceFailureException(
        "Database unavailable"
      ))
      .thenReturn(List.of(
        new ScheduledConfirmation(inquiryId, nextRun)
      ));

    listener.recoverAfterRestart();

    var retry = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).schedule(
      retry.capture(),
      eq(NOW.plusSeconds(60))
    );

    retry.getValue().run();

    verify(queue, times(2)).findUnfinishedConfirmations();
    verify(scheduler).schedule(any(Runnable.class), eq(nextRun));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldStopRecoveryAfterMaximumAttempts() {
    when(queue.findUnfinishedConfirmations())
      .thenThrow(new CannotCreateTransactionException(
        "Database unavailable"
      ));

    listener.recoverAfterRestart();

    var retry = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).schedule(
      retry.capture(),
      eq(NOW.plusSeconds(60))
    );

    retry.getValue().run();

    verify(scheduler, times(2)).schedule(
      retry.capture(),
      eq(NOW.plusSeconds(60))
    );

    retry.getValue().run();

    verify(queue, times(3)).findUnfinishedConfirmations();
    verify(scheduler, times(2))
      .schedule(any(Runnable.class), any(Instant.class));

    verifyNoInteractions(processor);
  }

  @Test
  void shouldHandleRejectedRecoveryScheduling() {
    when(queue.findUnfinishedConfirmations())
      .thenThrow(new DataAccessResourceFailureException(
        "Database unavailable"
      ));

    when(scheduler.schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    )).thenThrow(new RejectedExecutionException(
      "Scheduler unavailable"
    ));

    listener.recoverAfterRestart();

    verify(queue).findUnfinishedConfirmations();
    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    );

    verifyNoInteractions(processor);
  }

  @Test
  void shouldPropagateUnexpectedRecoveryFailure() {
    when(queue.findUnfinishedConfirmations())
      .thenThrow(new IllegalStateException("Unexpected failure"));

    assertThatThrownBy(listener::recoverAfterRestart)
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Unexpected failure");

    verifyNoInteractions(scheduler, processor);
  }

  private void executeScheduledTask() {
    listener.onConfirmationRequested(event);

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).schedule(task.capture(), eq(NOW));

    task.getValue().run();
  }
}
