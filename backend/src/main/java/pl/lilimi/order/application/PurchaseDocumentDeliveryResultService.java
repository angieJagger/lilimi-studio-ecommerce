package pl.lilimi.order.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.order.persistence.PurchaseDocumentRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Service
public class PurchaseDocumentDeliveryResultService {

  private static final Logger log = LoggerFactory.getLogger(
    PurchaseDocumentDeliveryResultService.class
  );

  private static final List<Duration> RETRY_DELAYS = List.of(
    Duration.ofMinutes(1),
    Duration.ofMinutes(5),
    Duration.ofMinutes(15),
    Duration.ofHours(1)
  );

  private final PurchaseDocumentRepository queue;
  private final Clock clock;

  public PurchaseDocumentDeliveryResultService(
    PurchaseDocumentRepository queue,
    Clock clock
  ) {
    this.queue = queue;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void markSent(UUID orderId, UUID claimId) {
    boolean updated = queue.markDeliverySent(
      orderId,
      claimId,
      clock.instant()
    );

    if (!updated) {
      log.warn(
        "Purchase delivery result ignored: orderId={}, claimId={}",
        orderId,
        claimId
      );
    }
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void recordFailure(
    UUID orderId,
    UUID claimId,
    int previousAttempts,
    String errorCode
  ) {
    if (previousAttempts < 0) {
      throw new IllegalArgumentException(
        "Previous attempts must not be negative"
      );
    }

    boolean retry = previousAttempts < RETRY_DELAYS.size();
    var now = clock.instant();
    var nextAttemptAt = retry
      ? now.plus(RETRY_DELAYS.get(previousAttempts))
      : now;

    boolean updated = queue.recordDeliveryFailure(
      orderId,
      claimId,
      retry,
      nextAttemptAt,
      errorCode
    );

    if (!updated) {
      log.warn(
        "Purchase delivery failure ignored: orderId={}, claimId={}",
        orderId,
        claimId
      );
      return;
    }

    log.warn(
      "Purchase delivery failed: orderId={}, retry={}",
      orderId,
      retry
    );
  }
}
