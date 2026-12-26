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
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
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

  private static final int RECOVERY_BATCH_SIZE = 50;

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
      CLOCK,
      RECOVERY_BATCH_SIZE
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

    verify(processor).process(inquiryId);
    verify(queue).findNextRunAt(inquiryId);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldNotScheduleImmediateRetryAfterProcessingFailure() {
    doThrow(new IllegalStateException("Processing interrupted"))
      .when(processor).process(inquiryId);

    executeScheduledTask();

    verify(processor).process(inquiryId);
    verifyNoInteractions(queue);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldNotScheduleImmediateRetryWhenDatabaseLookupFails() {
    when(queue.findNextRunAt(inquiryId))
      .thenThrow(new DataAccessResourceFailureException(
        "Database unavailable"
      ));

    executeScheduledTask();

    verify(processor).process(inquiryId);
    verify(queue).findNextRunAt(inquiryId);
    verifyNoMoreInteractions(scheduler);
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
  void shouldRecoverRejectedTaskWithoutAnotherConfirmationEvent() {
    when(scheduler.schedule(any(Runnable.class), eq(NOW)))
      .thenThrow(new RejectedExecutionException("Scheduler unavailable"))
      .thenReturn(null);

    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE)).thenReturn(List.of(
      new ScheduledConfirmation(inquiryId, NOW)
    ));

    when(queue.findNextRunAt(inquiryId)).thenReturn(Optional.empty());

    listener.onConfirmationRequested(event);

    verifyNoInteractions(processor);

    listener.recoverAfterRestart();

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler, times(2)).schedule(task.capture(), eq(NOW));

    task.getValue().run();

    verify(processor).process(inquiryId);
    verify(queue).findNextRunAt(inquiryId);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldRecoverUnfinishedConfirmationsAfterRestart() {
    var secondInquiryId = UUID.randomUUID();
    var overdue = NOW.minusSeconds(60);
    var future = NOW.plusSeconds(300);

    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE)).thenReturn(List.of(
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
    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE)).thenReturn(List.of());

    listener.recoverAfterRestart();

    verify(queue).findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE);
    verifyNoInteractions(scheduler, processor);
  }

  @Test
  void shouldNotDuplicateAlreadyScheduledConfirmationDuringRecovery() {
    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE)).thenReturn(List.of(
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

    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE))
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

    verify(queue, times(2)).findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE);
    verify(scheduler).schedule(any(Runnable.class), eq(nextRun));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldStopRecoveryAfterMaximumAttempts() {
    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE))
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

    verify(queue, times(3)).findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE);
    verify(scheduler, times(2))
      .schedule(any(Runnable.class), any(Instant.class));

    verifyNoInteractions(processor);
  }

  @Test
  void shouldHandleRejectedRecoveryScheduling() {
    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE))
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

    verify(queue).findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE);
    verify(scheduler).schedule(
      any(Runnable.class),
      eq(NOW.plusSeconds(60))
    );

    verifyNoInteractions(processor);
  }

  @Test
  void shouldPropagateUnexpectedRecoveryFailure() {
    when(queue.findUnfinishedBatch(Optional.empty(), RECOVERY_BATCH_SIZE))
      .thenThrow(new IllegalStateException("Unexpected failure"));

    assertThatThrownBy(listener::recoverAfterRestart)
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Unexpected failure");

    verifyNoInteractions(scheduler, processor);
  }

  @Test
  void shouldRecoverRejectedTaskDuringScheduledRecovery() {
    when(scheduler.schedule(any(Runnable.class), eq(NOW)))
      .thenThrow(new RejectedExecutionException("Scheduler unavailable"))
      .thenReturn(null);

    when(queue.findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE)).thenReturn(List.of(
      new ScheduledConfirmation(inquiryId, NOW)
    ));

    when(queue.findNextRunAt(inquiryId)).thenReturn(Optional.empty());

    listener.onConfirmationRequested(event);

    verifyNoInteractions(processor);

    listener.recoverDueConfirmations();

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler, times(2)).schedule(task.capture(), eq(NOW));

    task.getValue().run();

    verify(processor).process(inquiryId);
    verify(queue).findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE);
    verify(queue).findNextRunAt(inquiryId);
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldNotDuplicateScheduledConfirmationDuringPeriodicRecovery() {
    when(queue.findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE)).thenReturn(List.of(
      new ScheduledConfirmation(inquiryId, NOW)
    ));

    listener.onConfirmationRequested(event);
    listener.recoverDueConfirmations();

    verify(scheduler).schedule(any(Runnable.class), eq(NOW));
    verifyNoMoreInteractions(scheduler);
    verifyNoInteractions(processor);
  }

  @Test
  void shouldRecoverDuringNextCycleAfterDatabaseFailure() {
    when(queue.findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE))
      .thenThrow(new DataAccessResourceFailureException("Database unavailable"))
      .thenReturn(List.of(
        new ScheduledConfirmation(inquiryId, NOW)
      ));

    listener.recoverDueConfirmations();

    verifyNoInteractions(scheduler, processor);

    listener.recoverDueConfirmations();

    verify(queue, times(2)).findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE);
    verify(scheduler).schedule(any(Runnable.class), eq(NOW));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldRecoverUnfinishedConfirmationsInBatches() {
    var batchListener = new InquiryConfirmationListener(
      processor, queue, scheduler, CLOCK, 2
    );

    var first = new ScheduledConfirmation(inquiryId, NOW);
    var second = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.plusSeconds(10)
    );
    var third = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.plusSeconds(20)
    );

    when(queue.findUnfinishedBatch(Optional.empty(), 2))
      .thenReturn(List.of(first, second));

    when(queue.findUnfinishedBatch(Optional.of(second), 2))
      .thenReturn(List.of(third));

    batchListener.recoverAfterRestart();
    executeNextBatchTask(second.nextRunAt());

    verify(queue).findUnfinishedBatch(Optional.empty(), 2);
    verify(queue).findUnfinishedBatch(Optional.of(second), 2);
    verifyNoMoreInteractions(queue);

    verify(scheduler).schedule(any(Runnable.class), eq(first.nextRunAt()));
    verify(scheduler).schedule(any(Runnable.class), eq(third.nextRunAt()));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldResumeRecoveryFromLastCursorAfterDatabaseFailure() {
    var batchListener = new InquiryConfirmationListener(
      processor, queue, scheduler, CLOCK, 2
    );

    var first = new ScheduledConfirmation(inquiryId, NOW);
    var second = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.plusSeconds(10)
    );
    var third = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.plusSeconds(20)
    );

    when(queue.findUnfinishedBatch(Optional.empty(), 2))
      .thenReturn(List.of(first, second));

    when(queue.findUnfinishedBatch(Optional.of(second), 2))
      .thenThrow(new DataAccessResourceFailureException(
        "Database unavailable"
      ))
      .thenReturn(List.of(third));

    batchListener.recoverAfterRestart();
    executeNextBatchTask(second.nextRunAt());

    var retry = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).schedule(
      retry.capture(),
      eq(NOW.plusSeconds(60))
    );

    retry.getValue().run();

    verify(queue).findUnfinishedBatch(Optional.empty(), 2);
    verify(queue, times(2)).findUnfinishedBatch(Optional.of(second), 2);
    verifyNoMoreInteractions(queue);

    verify(scheduler).schedule(any(Runnable.class), eq(first.nextRunAt()));
    verify(scheduler).schedule(any(Runnable.class), eq(third.nextRunAt()));
    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldRecoverConfirmationDuringNextCycleAfterProcessingFailure() {
    doThrow(new IllegalStateException("Processing interrupted"))
      .doNothing()
      .when(processor).process(inquiryId);

    when(queue.findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE))
      .thenReturn(List.of(
        new ScheduledConfirmation(inquiryId, NOW)
      ));

    when(queue.findNextRunAt(inquiryId))
      .thenReturn(Optional.empty());

    executeScheduledTask();

    verify(processor).process(inquiryId);
    verifyNoInteractions(queue);
    verifyNoMoreInteractions(scheduler);

    listener.recoverDueConfirmations();

    var recoveredTask = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler, times(2))
      .schedule(recoveredTask.capture(), eq(NOW));

    recoveredTask.getValue().run();

    verify(processor, times(2)).process(inquiryId);
    verify(queue).findDueConfirmations(NOW, Optional.empty(), RECOVERY_BATCH_SIZE);
    verify(queue).findNextRunAt(inquiryId);
    verifyNoMoreInteractions(scheduler, queue);
  }

  @Test
  void shouldDeferNextBatchUntilLastScheduledConfirmationIsDue() {
    var batchListener = new InquiryConfirmationListener(
      processor, queue, scheduler, CLOCK, 2
    );

    var first = new ScheduledConfirmation(inquiryId, NOW);
    var second = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.plusSeconds(10)
    );

    when(queue.findUnfinishedBatch(Optional.empty(), 2))
      .thenReturn(List.of(first, second));

    batchListener.recoverAfterRestart();

    verify(queue).findUnfinishedBatch(Optional.empty(), 2);
    verifyNoMoreInteractions(queue);

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(first.nextRunAt())
    );

    verify(scheduler, times(2)).schedule(
      any(Runnable.class),
      eq(second.nextRunAt())
    );

    verifyNoMoreInteractions(scheduler);
  }

  @Test
  void shouldAdvanceAndResetRecoveryCursorAfterLastBatch() {
    var batchListener = new InquiryConfirmationListener(
      processor, queue, scheduler, CLOCK, 2
    );

    var first = new ScheduledConfirmation(
      inquiryId, NOW.minusSeconds(30)
    );
    var second = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.minusSeconds(20)
    );
    var third = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.minusSeconds(10)
    );

    when(queue.findDueConfirmations(NOW, Optional.empty(), 2))
      .thenReturn(List.of(first, second))
      .thenReturn(List.of());

    when(queue.findDueConfirmations(NOW, Optional.of(second), 2))
      .thenReturn(List.of(third));

    batchListener.recoverDueConfirmations();
    batchListener.recoverDueConfirmations();
    batchListener.recoverDueConfirmations();

    var order = inOrder(queue);

    order.verify(queue).findDueConfirmations(NOW, Optional.empty(), 2);
    order.verify(queue).findDueConfirmations(NOW, Optional.of(second), 2);
    order.verify(queue).findDueConfirmations(NOW, Optional.empty(), 2);
    order.verifyNoMoreInteractions();
  }

  @Test
  void shouldPreserveRecoveryCursorAfterDatabaseFailure() {
    var batchListener = new InquiryConfirmationListener(
      processor, queue, scheduler, CLOCK, 2
    );

    var first = new ScheduledConfirmation(
      inquiryId, NOW.minusSeconds(30)
    );
    var second = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.minusSeconds(20)
    );
    var third = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.minusSeconds(10)
    );

    when(queue.findDueConfirmations(NOW, Optional.empty(), 2))
      .thenReturn(List.of(first, second));

    when(queue.findDueConfirmations(NOW, Optional.of(second), 2))
      .thenThrow(new DataAccessResourceFailureException(
        "Database unavailable"
      ))
      .thenReturn(List.of(third));

    batchListener.recoverDueConfirmations();
    batchListener.recoverDueConfirmations();
    batchListener.recoverDueConfirmations();

    verify(queue).findDueConfirmations(NOW, Optional.empty(), 2);
    verify(queue, times(2))
      .findDueConfirmations(NOW, Optional.of(second), 2);

    verify(scheduler).schedule(
      any(Runnable.class),
      eq(third.nextRunAt())
    );

    verifyNoMoreInteractions(queue);
  }

  @Test
  void shouldKeepFixedCutoffUntilRecoveryCycleCompletes() {
    var currentTime = new AtomicReference<>(NOW);
    var clock = mock(Clock.class);

    when(clock.instant()).thenAnswer(_ -> currentTime.get());

    var batchListener = new InquiryConfirmationListener(
      processor, queue, scheduler, clock, 2
    );

    var first = new ScheduledConfirmation(
      inquiryId, NOW.minusSeconds(30)
    );
    var second = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.minusSeconds(20)
    );
    var third = new ScheduledConfirmation(
      UUID.randomUUID(), NOW.minusSeconds(10)
    );

    when(queue.findDueConfirmations(NOW, Optional.empty(), 2))
      .thenReturn(List.of(first, second));

    when(queue.findDueConfirmations(NOW, Optional.of(second), 2))
      .thenReturn(List.of(third));

    batchListener.recoverDueConfirmations();

    currentTime.set(NOW.plusSeconds(900));
    batchListener.recoverDueConfirmations();

    currentTime.set(NOW.plusSeconds(1800));
    batchListener.recoverDueConfirmations();

    var order = inOrder(queue);

    order.verify(queue)
      .findDueConfirmations(NOW, Optional.empty(), 2);

    order.verify(queue)
      .findDueConfirmations(NOW, Optional.of(second), 2);

    order.verify(queue)
      .findDueConfirmations(NOW.plusSeconds(1800), Optional.empty(), 2);

    order.verifyNoMoreInteractions();
  }

  private void executeNextBatchTask(Instant scheduledAt) {
    var tasks = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler, times(2)).schedule(
      tasks.capture(),
      eq(scheduledAt)
    );

    tasks.getAllValues().getLast().run();
  }

  private void executeScheduledTask() {
    listener.onConfirmationRequested(event);

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).schedule(task.capture(), eq(NOW));

    task.getValue().run();
  }
}
