package pl.lilimi.payment.stripe;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.domain.PaymentAttemptStatus;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Component
@ConditionalOnProperty(
  prefix = "lilimi.payments.stripe",
  name = "enabled",
  havingValue = "true"
)
public class PaymentMethodLookupListener {

  private static final Logger log =
    LoggerFactory.getLogger(PaymentMethodLookupListener.class);

  private final PaymentMethodLookupWorker worker;
  private final PaymentAttemptRepository attempts;
  private final TaskScheduler scheduler;
  private final Clock clock;
  private final Set<UUID> scheduled = new HashSet<>();

  public PaymentMethodLookupListener(
    PaymentMethodLookupWorker worker,
    PaymentAttemptRepository attempts,
    @Qualifier("paymentMethodScheduler") TaskScheduler scheduler,
    Clock clock
  ) {
    this.worker = worker;
    this.attempts = attempts;
    this.scheduler = scheduler;
    this.clock = clock;
  }

  @TransactionalEventListener(
    phase = TransactionPhase.AFTER_COMMIT
  )
  public void onPaymentConfirmed(
    PaymentMethodLookupRequested event
  ) {
    schedule(event.paymentAttemptId(), clock.instant());
  }

  @EventListener(ApplicationReadyEvent.class)
  public void recoverAfterRestart() {
    var unfinished = attempts.findUnfinishedPaymentMethodLookups(
      PaymentAttemptStatus.SUCCEEDED
    );

    for (var attempt : unfinished) {
      schedule(attempt.getId(), nextRun(attempt));
    }
  }

  private synchronized void schedule(UUID attemptId, Instant when) {
    if (!scheduled.add(attemptId)) {
      return;
    }

    try {
      scheduler.schedule(() -> execute(attemptId), when);
    } catch (RuntimeException exception) {
      scheduled.remove(attemptId);
      log.error(
        "Could not schedule payment method lookup: attemptId={}",
        attemptId
      );
    }
  }

  private void execute(UUID attemptId) {
    Instant retryAt = null;

    try {
      var optional = attempts.findById(attemptId);

      if (optional.isEmpty()) {
        return;
      }

      var attempt = optional.orElseThrow();

      if (!needsLookup(attempt)) {
        return;
      }

      // Respect a retry time already saved in the database.
      if (nextRun(attempt).isAfter(clock.instant())) {
        retryAt = nextRun(attempt);
      } else {
        worker.processAttempt(attemptId);

        var updated = attempts.findById(attemptId);

        if (updated.isPresent() && needsLookup(updated.orElseThrow())) {
          retryAt = nextRun(updated.orElseThrow());

          // Protect against an immediate loop if saving the result failed.
          if (!retryAt.isAfter(clock.instant())) {
            retryAt = clock.instant().plus(Duration.ofMinutes(1));
          }
        }
      }
    } catch (RuntimeException exception) {
      log.warn(
        "Payment method task interrupted: attemptId={}",
        attemptId
      );
      retryAt = clock.instant().plus(Duration.ofMinutes(1));
    } finally {
      synchronized (this) {
        scheduled.remove(attemptId);
      }

      if (retryAt != null) {
        schedule(attemptId, retryAt);
      }
    }
  }

  private Instant nextRun(PaymentAttempt attempt) {
    var next = attempt.getPaymentMethodLookupNextAt();
    return next == null ? clock.instant() : next;
  }

  private static boolean needsLookup(PaymentAttempt attempt) {
    return attempt.getStatus() == PaymentAttemptStatus.SUCCEEDED
      && attempt.getPaymentMethodType() == null
      && attempt.getPaymentMethodLookupAttempts() < 5;
  }
}
