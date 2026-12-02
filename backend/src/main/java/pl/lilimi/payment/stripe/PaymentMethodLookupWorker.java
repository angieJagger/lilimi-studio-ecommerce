package pl.lilimi.payment.stripe;

import com.stripe.exception.StripeException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.order.domain.OrderStatus;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.order.persistence.PurchaseDocumentRepository;
import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.domain.PaymentAttemptStatus;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Component
@ConditionalOnProperty(
  prefix = "lilimi.payments.stripe",
  name = "enabled",
  havingValue = "true"
)
public class PaymentMethodLookupWorker {

  private static final Logger log =
    LoggerFactory.getLogger(PaymentMethodLookupWorker.class);

  private static final List<Duration> RETRY_DELAYS = List.of(
    Duration.ofMinutes(1),
    Duration.ofMinutes(5),
    Duration.ofMinutes(15),
    Duration.ofHours(1),
    Duration.ofHours(24)
  );

  private final PaymentAttemptRepository attempts;
  private final StripePaymentMethodGateway gateway;
  private final Clock clock;
  private final TransactionTemplate transaction;

  private final OrderRepository orders;
  private final PurchaseDocumentRepository purchaseDocuments;

  public PaymentMethodLookupWorker(
    PaymentAttemptRepository attempts,
    StripePaymentMethodGateway gateway,
    Clock clock,
    PlatformTransactionManager transactionManager,
    OrderRepository orders,
    PurchaseDocumentRepository purchaseDocuments
  ) {
    this.attempts = attempts;
    this.gateway = gateway;
    this.clock = clock;

    this.transaction = new TransactionTemplate(transactionManager);
    this.transaction.setPropagationBehavior(
      TransactionDefinition.PROPAGATION_REQUIRES_NEW
    );
    this.orders = orders;
    this.purchaseDocuments = purchaseDocuments;
  }

  private void process(PaymentAttempt snapshot) {
    final String method;

    try {
      // No database transaction is held during the Stripe request.
      method = gateway.fetch(snapshot);
    } catch (StripeException | RuntimeException exception) {
      recordFailure(snapshot);
      return;
    }

    transaction.executeWithoutResult(status -> {
      // Lock order matches the webhook: order first, payment second.
      var order = orders.findByIdForUpdate(snapshot.getOrderId())
        .orElseThrow();

      var current = attempts.findByIdForUpdate(snapshot.getId())
        .orElseThrow();

      if (!canUpdate(current, snapshot)) {
        return;
      }

      current.recordPaymentMethodType(method);
      attempts.saveAndFlush(current);

      if (order.getStatus() != OrderStatus.CANCELLED) {
        purchaseDocuments.enqueue(
          current.getOrderId(),
          current.getPaidAt(),
          !current.isLivemode()
        );
      }
    });
  }

  private void recordFailure(PaymentAttempt snapshot) {
    transaction.executeWithoutResult(status -> {
      var order = orders.findByIdForUpdate(snapshot.getOrderId())
        .orElseThrow();

      var current = attempts.findByIdForUpdate(snapshot.getId())
        .orElseThrow();

      if (!canUpdate(current, snapshot)) {
        return;
      }

      int failures = current.getPaymentMethodLookupAttempts();

      current.postponePaymentMethodLookup(
        clock.instant().plus(RETRY_DELAYS.get(failures))
      );

      attempts.saveAndFlush(current);

      boolean exhausted =
        current.getPaymentMethodLookupAttempts() >= RETRY_DELAYS.size();

      if (exhausted && order.getStatus() != OrderStatus.CANCELLED) {
        purchaseDocuments.enqueue(
          current.getOrderId(),
          current.getPaidAt(),
          !current.isLivemode()
        );
      }

      log.warn(
        "Payment method lookup failed: attemptId={}, failures={}, exhausted={}",
        current.getId(),
        current.getPaymentMethodLookupAttempts(),
        exhausted
      );
    });
  }

  private static boolean canUpdate(
    PaymentAttempt current,
    PaymentAttempt snapshot
  ) {
    return current.getStatus() == PaymentAttemptStatus.SUCCEEDED
      && current.getPaymentMethodType() == null
      && current.getPaymentMethodLookupAttempts()
      == snapshot.getPaymentMethodLookupAttempts()
      && current.getPaymentMethodLookupAttempts()
      < RETRY_DELAYS.size();
  }

  public void processAttempt(java.util.UUID attemptId) {
    try {
      var optional = attempts.findById(attemptId);

      if (optional.isEmpty()) {
        return;
      }

      var attempt = optional.orElseThrow();

      if (attempt.getStatus() != PaymentAttemptStatus.SUCCEEDED
        || attempt.getPaymentMethodType() != null
        || attempt.getPaymentMethodLookupAttempts() >= 5) {
        return;
      }

      process(attempt);
    } catch (RuntimeException exception) {
      log.warn(
        "Payment method lookup could not complete: attemptId={}",
        attemptId
      );
    }
  }
}
