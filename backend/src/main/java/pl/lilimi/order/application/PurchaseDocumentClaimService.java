package pl.lilimi.order.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.order.persistence.PurchaseDocumentRepository;
import pl.lilimi.order.persistence.PurchaseDocumentRepository.PendingDocument;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class PurchaseDocumentClaimService {

  private final PurchaseDocumentRepository queue;
  private final Clock clock;
  private final Duration claimDuration;

  public PurchaseDocumentClaimService(
    PurchaseDocumentRepository queue,
    Clock clock,
    @Value("${lilimi.mail.purchase-document.claim-duration:PT5M}")
    Duration claimDuration
  ) {
    this.queue = queue;
    this.clock = clock;
    this.claimDuration = Objects.requireNonNull(claimDuration);

    if (claimDuration.isZero() || claimDuration.isNegative()) {
      throw new IllegalArgumentException(
        "Purchase document claim duration must be positive"
      );
    }
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Optional<Claim> claimNext() {
    var now = clock.instant();
    var pending = queue.lockNext(now);

    if (pending.isEmpty()) {
      return Optional.empty();
    }

    var entry = pending.orElseThrow();
    var claimId = UUID.randomUUID();

    queue.claimDelivery(
      entry.orderId(),
      claimId,
      now,
      now.plus(claimDuration)
    );

    return Optional.of(new Claim(claimId, entry));
  }

  public record Claim(
    UUID claimId,
    PendingDocument entry
  ) {
    public Claim {
      Objects.requireNonNull(claimId);
      Objects.requireNonNull(entry);
    }

    @Override
    public String toString() {
      return "Claim[claimId=" + claimId
        + ", orderId=" + entry.orderId() + "]";
    }
  }
}
