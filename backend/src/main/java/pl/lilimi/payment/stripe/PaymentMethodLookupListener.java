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
import pl.lilimi.payment.domain.PaymentMethodLookupPolicy;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.time.Instant;
import java.util.Optional;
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
      PaymentAttemptStatus.SUCCEEDED,
      PaymentMethodLookupPolicy.MAX_ATTEMPTS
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
      var nextLookup = nextLookupTime(attemptId);

      if (nextLookup.isEmpty()) {
        return;
      }

      var scheduledAt = nextLookup.orElseThrow();

      if (scheduledAt.isAfter(clock.instant())) {
        retryAt = scheduledAt;
        return;
      }

      worker.processAttempt(attemptId);

      retryAt = nextLookupTime(attemptId).orElse(null);

      // Prevent an immediate retry loop if saving the result failed.
      if (retryAt != null && !retryAt.isAfter(clock.instant())) {
        retryAt = clock.instant().plus(Duration.ofMinutes(1));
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

  private Optional<Instant> nextLookupTime(UUID attemptId) {
    return attempts.findById(attemptId)
      .filter(PaymentMethodLookupPolicy::canLookup)
      .map(this::nextRun);
  }

  private Instant nextRun(PaymentAttempt attempt) {
    var next = attempt.getPaymentMethodLookupNextAt();
    return next == null ? clock.instant() : next;
  }
}
