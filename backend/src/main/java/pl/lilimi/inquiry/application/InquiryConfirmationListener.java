package pl.lilimi.inquiry.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository.ScheduledConfirmation;

import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class InquiryConfirmationListener {

  private static final Logger log =
    LoggerFactory.getLogger(InquiryConfirmationListener.class);

  private static final Duration RECOVERY_DELAY = Duration.ofMinutes(1);
  private static final int MAX_RECOVERY_ATTEMPTS = 3;

  private final InquiryConfirmationEmailProcessor processor;
  private final InquiryConfirmationEmailRepository queue;
  private final TaskScheduler scheduler;
  private final Clock clock;
  private final int recoveryBatchSize;
  private final Set<UUID> scheduled = ConcurrentHashMap.newKeySet();
  private Optional<RecoveryCursor> recoveryCursor = Optional.empty();

  public InquiryConfirmationListener(
    InquiryConfirmationEmailProcessor processor,
    InquiryConfirmationEmailRepository queue,
    TaskScheduler scheduler,
    Clock clock,
    int recoveryBatchSize
  ) {
    this.processor = processor;
    this.queue = queue;
    this.scheduler = scheduler;
    this.clock = clock;
    this.recoveryBatchSize = recoveryBatchSize;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onConfirmationRequested(
    InquiryConfirmationRequested event
  ) {
    schedule(event.inquiryId(), clock.instant());
  }

  @EventListener(ApplicationReadyEvent.class)
  public void recoverAfterRestart() {
    recoverUnfinishedConfirmations(Optional.empty(), 1);
  }

  public void recoverDueConfirmations() {
    try {
      var cutoff = recoveryCursor
        .map(RecoveryCursor::cutoff)
        .orElseGet(clock::instant);

      var confirmations = queue.findDueConfirmations(
        cutoff,
        recoveryCursor.map(RecoveryCursor::lastConfirmation),
        recoveryBatchSize
      );

      for (var confirmation : confirmations) {
        schedule(
          confirmation.inquiryId(),
          confirmation.nextRunAt()
        );
      }

      recoveryCursor = confirmations.size() == recoveryBatchSize
        ? Optional.of(new RecoveryCursor(cutoff, confirmations.getLast()))
        : Optional.empty();

    } catch (
      DataAccessResourceFailureException
      | TransientDataAccessException
      | CannotCreateTransactionException exception
    ) {
      log.warn(
        "Scheduled inquiry confirmation recovery failed: errorType={}",
        exception.getClass().getSimpleName()
      );
    }
  }

  private void recoverUnfinishedConfirmations(
    Optional<ScheduledConfirmation> cursor,
    int attempt
  ) {
    try {
      var batch = queue.findUnfinishedBatch(cursor, recoveryBatchSize);

      for (var confirmation : batch) {
        schedule(
          confirmation.inquiryId(),
          confirmation.nextRunAt()
        );
      }

      if (batch.size() == recoveryBatchSize) {
        scheduleNextBatch(batch.getLast());
      }
    } catch (
      DataAccessResourceFailureException
      | TransientDataAccessException
      | CannotCreateTransactionException exception
    ) {
      log.warn(
        "Inquiry confirmation recovery failed: attempt={}, errorType={}",
        attempt,
        exception.getClass().getSimpleName()
      );

      scheduleRecoveryRetry(cursor, attempt);
    }
  }

  private void scheduleNextBatch(ScheduledConfirmation last) {
    try {
      scheduler.schedule(
        () -> recoverUnfinishedConfirmations(Optional.of(last), 1),
        last.nextRunAt()
      );
    } catch (RejectedExecutionException exception) {
      log.error(
        "Next inquiry confirmation batch scheduling rejected: errorType={}",
        exception.getClass().getSimpleName()
      );
    }
  }

  private void scheduleRecoveryRetry(
    Optional<ScheduledConfirmation> cursor,
    int attempt
  ) {
    if (attempt >= MAX_RECOVERY_ATTEMPTS) {
      log.error("Inquiry confirmation recovery attempts exhausted");
      return;
    }

    try {
      scheduler.schedule(
        () -> recoverUnfinishedConfirmations(cursor, attempt + 1),
        clock.instant().plus(RECOVERY_DELAY)
      );
    } catch (RejectedExecutionException exception) {
      log.error(
        "Inquiry confirmation recovery scheduling rejected: errorType={}",
        exception.getClass().getSimpleName()
      );
    }
  }

  private void schedule(UUID inquiryId, Instant when) {
    if (!scheduled.add(inquiryId)) {
      return;
    }

    try {
      scheduler.schedule(() -> execute(inquiryId), when);
    } catch (RuntimeException exception) {
      scheduled.remove(inquiryId);

      log.error(
        "Could not schedule inquiry confirmation: inquiryId={}, errorType={}",
        inquiryId,
        exception.getClass().getSimpleName()
      );
    }
  }

  private void execute(UUID inquiryId) {
    Optional<Instant> nextRun;

    try {
      processor.process(inquiryId);
      nextRun = queue.findNextRunAt(inquiryId);
    } catch (RuntimeException exception) {
      log.warn(
        "Inquiry confirmation processing interrupted: inquiryId={}, errorType={}",
        inquiryId,
        exception.getClass().getSimpleName()
      );
      return;
    } finally {
      scheduled.remove(inquiryId);
    }

    nextRun
      .filter(nextRunAt -> nextRunAt.isAfter(clock.instant()))
      .ifPresent(nextRunAt -> schedule(inquiryId, nextRunAt));
  }

  private record RecoveryCursor(
    Instant cutoff,
    ScheduledConfirmation lastConfirmation
  ) {}
}
