package pl.lilimi.order.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class PurchaseDocumentProcessor {

  private final PurchaseDocumentClaimService claims;
  private final PurchaseDocumentPreparationService preparation;
  private final PurchaseDocumentMailService mail;
  private final PurchaseDocumentDeliveryResultService results;

  public PurchaseDocumentProcessor(
    PurchaseDocumentClaimService claims,
    PurchaseDocumentPreparationService preparation,
    PurchaseDocumentMailService mail,
    PurchaseDocumentDeliveryResultService results
  ) {
    this.claims = claims;
    this.preparation = preparation;
    this.mail = mail;
    this.results = results;
  }

  @Transactional(propagation = Propagation.NEVER)
  public boolean processNext() {
    var pending = claims.claimNext();

    if (pending.isEmpty()) {
      return false;
    }

    var claim = pending.orElseThrow();

    Optional<PreparedPurchaseDocument> prepared;

    try {
      prepared = preparation.prepare(claim);
    } catch (RuntimeException exception) {
      results.recordFailure(
        claim.entry().orderId(),
        claim.claimId(),
        claim.entry().attempts(),
        "DOCUMENT_GENERATION_FAILED"
      );

      return true;
    }

    if (prepared.isEmpty()) {
      return true;
    }

    var delivery = prepared.orElseThrow();

    try {
      mail.send(
        delivery.orderId(),
        delivery.message(),
        delivery.pdf()
      );
    } catch (RuntimeException exception) {
      results.recordFailure(
        delivery.orderId(),
        delivery.claimId(),
        delivery.previousAttempts(),
        "SMTP_SEND_FAILED"
      );

      return true;
    }

    results.markSent(
      delivery.orderId(),
      delivery.claimId()
    );

    return true;
  }
}
