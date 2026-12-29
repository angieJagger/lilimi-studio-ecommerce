package pl.lilimi.payment.stripe;

import com.stripe.exception.StripeException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.domain.PaymentMethodLookupPolicy;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.util.UUID;
import java.util.function.Consumer;

@Component
@ConditionalOnProperty(
  prefix = "lilimi.payments.stripe",
  name = "enabled",
  havingValue = "true"
)
public class PaymentMethodLookupWorker {

  private static final Logger log =
    LoggerFactory.getLogger(PaymentMethodLookupWorker.class);

  private final PaymentAttemptRepository attempts;
  private final StripePaymentMethodGateway gateway;
  private final Clock clock;
  private final TransactionTemplate transaction;
  private final OrderRepository orders;

  public PaymentMethodLookupWorker(
    PaymentAttemptRepository attempts,
    StripePaymentMethodGateway gateway,
    Clock clock,
    PlatformTransactionManager transactionManager,
    OrderRepository orders
  ) {
    this.attempts = attempts;
    this.gateway = gateway;
    this.clock = clock;
    this.orders = orders;

    this.transaction = new TransactionTemplate(transactionManager);
    this.transaction.setPropagationBehavior(
      TransactionDefinition.PROPAGATION_REQUIRES_NEW
    );
  }

  private void updateIfCurrent(
    PaymentAttempt snapshot,
    Consumer<PaymentAttempt> update
  ) {
    transaction.executeWithoutResult(_ -> {
      // Acquire locks in the same order as the Stripe webhook.
      orders.findByIdForUpdate(snapshot.getOrderId())
        .orElseThrow();

      var current = attempts.findByIdForUpdate(snapshot.getId())
        .orElseThrow();

      if (!canUpdate(current, snapshot)) {
        return;
      }

      update.accept(current);
    });
  }

  private void process(PaymentAttempt snapshot) {
    final String method;

    try {
      // No database transaction is held during the Stripe request.
      method = gateway.fetch(snapshot);
    } catch (StripeException | RuntimeException exception) {
      recordFailure(snapshot, exception);
      return;
    }

    updateIfCurrent(snapshot, current -> {
      current.recordPaymentMethodType(method);
      attempts.saveAndFlush(current);
    });
  }

  private void recordFailure(
    PaymentAttempt snapshot,
    Exception exception
  ) {
    boolean permanent =
      StripeLookupFailureClassifier.isPermanent(exception);

    updateIfCurrent(snapshot, current -> {
      if (permanent) {
        current.recordPermanentPaymentMethodLookupFailure();
      } else {
        current.recordPaymentMethodLookupFailure(clock.instant());
      }

      attempts.saveAndFlush(current);

      log.warn(
        "Payment method lookup failed: attemptId={}, failures={}, permanent={}, retryScheduled={}, exceptionType={}",
        current.getId(),
        current.getPaymentMethodLookupAttempts(),
        permanent,
        current.getPaymentMethodLookupNextAt() != null,
        exception.getClass().getSimpleName()
      );
    });
  }

  private static boolean canUpdate(
    PaymentAttempt current,
    PaymentAttempt snapshot
  ) {
    return PaymentMethodLookupPolicy.canLookup(current)
      && current.getPaymentMethodLookupAttempts()
      == snapshot.getPaymentMethodLookupAttempts();
  }

  public void processAttempt(UUID attemptId) {
    try {
      attempts.findById(attemptId)
        .filter(PaymentMethodLookupPolicy::canLookup)
        .ifPresent(this::process);
    } catch (RuntimeException exception) {
      log.warn(
        "Payment method lookup could not complete: attemptId={}, exceptionType={}",
        attemptId,
        exception.getClass().getSimpleName()
      );
    }
  }
}
