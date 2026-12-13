package pl.lilimi.order.application;

import java.util.Objects;
import java.util.UUID;

public record PreparedPurchaseDocument(
  UUID orderId,
  UUID claimId,
  int previousAttempts,
  OrderConfirmationMessage message,
  byte[] pdf
) {
  public PreparedPurchaseDocument {
    Objects.requireNonNull(orderId);
    Objects.requireNonNull(claimId);
    Objects.requireNonNull(message);
    Objects.requireNonNull(pdf);

    if (previousAttempts < 0 || pdf.length == 0) {
      throw new IllegalArgumentException(
        "Invalid prepared purchase document"
      );
    }

    pdf = pdf.clone();
  }

  @Override
  public byte[] pdf() {
    return pdf.clone();
  }

  @Override
  public String toString() {
    return "PreparedPurchaseDocument[orderId=" + orderId
      + ", claimId=" + claimId + "]";
  }
}
