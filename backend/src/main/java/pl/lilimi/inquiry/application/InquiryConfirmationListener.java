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

import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;

public class InquiryConfirmationListener {

  private static final Logger log =
    LoggerFactory.getLogger(InquiryConfirmationListener.class);

  private static final Duration RECOVERY_DELAY = Duration.ofMinutes(1);
  private static final int MAX_RECOVERY_ATTEMPTS = 3;

  private final InquiryConfirmationEmailProcessor processor;
  private final InquiryConfirmationEmailRepository queue;
  private final TaskScheduler scheduler;
  private final Clock clock;
  private final Set<UUID> scheduled = ConcurrentHashMap.newKeySet();

  public InquiryConfirmationListener(
    InquiryConfirmationEmailProcessor processor,
    InquiryConfirmationEmailRepository queue,
    TaskScheduler scheduler,
    Clock clock
  ) {
    this.processor = processor;
    this.queue = queue;
    this.scheduler = scheduler;
    this.clock = clock;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onConfirmationRequested(
    InquiryConfirmationRequested event
  ) {
    schedule(event.inquiryId(), clock.instant());
  }

  @EventListener(ApplicationReadyEvent.class)
  public void recoverAfterRestart() {
    recoverUnfinishedConfirmations(1);
  }

  private void recoverUnfinishedConfirmations(int attempt) {
    try {
      var unfinished = queue.findUnfinishedConfirmations();

      for (var confirmation : unfinished) {
        schedule(
          confirmation.inquiryId(),
          confirmation.nextRunAt()
        );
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

      scheduleRecoveryRetry(attempt);
    }
  }

  private void scheduleRecoveryRetry(int attempt) {
    if (attempt >= MAX_RECOVERY_ATTEMPTS) {
      log.error("Inquiry confirmation recovery attempts exhausted");
      return;
    }

    try {
      scheduler.schedule(
        () -> recoverUnfinishedConfirmations(attempt + 1),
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
    Instant retryAt = null;

    try {
      processor.process(inquiryId);

      retryAt = queue.findNextRunAt(inquiryId).orElse(null);

      if (retryAt != null && !retryAt.isAfter(clock.instant())) {
        retryAt = clock.instant().plus(RECOVERY_DELAY);
      }
    } catch (RuntimeException exception) {
      log.warn(
        "Inquiry confirmation processing interrupted: inquiryId={}, errorType={}",
        inquiryId,
        exception.getClass().getSimpleName()
      );

      retryAt = clock.instant().plus(RECOVERY_DELAY);
    } finally {
      scheduled.remove(inquiryId);

      if (retryAt != null) {
        schedule(inquiryId, retryAt);
      }
    }
  }
}
