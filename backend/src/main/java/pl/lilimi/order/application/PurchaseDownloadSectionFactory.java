package pl.lilimi.order.application;

import org.springframework.stereotype.Component;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.persistence.OrderItemRepository;

import java.time.Instant;

@Component
public class PurchaseDownloadSectionFactory {

  private final OrderItemRepository items;
  private final DigitalDownloadTokenIssuer tokenIssuer;
  private final DigitalDownloadEmailMessageFactory messages;

  public PurchaseDownloadSectionFactory(
    OrderItemRepository items,
    DigitalDownloadTokenIssuer tokenIssuer,
    DigitalDownloadEmailMessageFactory messages
  ) {
    this.items = items;
    this.tokenIssuer = tokenIssuer;
    this.messages = messages;
  }

  public Section create(Order order) {
    boolean hasDownloads =
      items.existsByOrder_IdAndKindAndDigitalPackageIdIsNotNull(
        order.getId(),
        "digital"
      );

    if (!hasDownloads) {
      return new Section("", null);
    }

    var issued = tokenIssuer.issue(order.getId());

    return new Section(
      messages.createDownloadSection(order, issued),
      issued.expiresAt()
    );
  }

  public record Section(String text, Instant expiresAt) {

    @Override
    public String toString() {
      return "Section[content=REDACTED, expiresAt="
        + expiresAt + "]";
    }
  }
}
