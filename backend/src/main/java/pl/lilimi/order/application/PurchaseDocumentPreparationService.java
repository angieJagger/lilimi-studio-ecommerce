package pl.lilimi.order.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.order.application.PurchaseDocumentClaimService.Claim;
import pl.lilimi.order.domain.OrderStatus;
import pl.lilimi.order.persistence.OrderItemRepository;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.order.persistence.PurchaseDocumentRepository;
import pl.lilimi.payment.domain.PaymentAttemptStatus;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Objects;

@Service
public class PurchaseDocumentPreparationService {

  private final PurchaseDocumentRepository queue;
  private final OrderRepository orders;
  private final OrderItemRepository items;
  private final PaymentAttemptRepository payments;
  private final OrderConfirmationMessageFactory messages;
  private final PurchaseDocumentPdf renderer;
  private final PurchaseDownloadSectionFactory downloadSections;
  private final Clock clock;
  private final String sellerDetails;
  private final String footerPl;
  private final String footerEn;
  private final Duration claimDuration;

  public PurchaseDocumentPreparationService(
    PurchaseDocumentRepository queue,
    OrderRepository orders,
    OrderItemRepository items,
    PaymentAttemptRepository payments,
    OrderConfirmationMessageFactory messages,
    PurchaseDocumentPdf renderer,
    PurchaseDownloadSectionFactory downloadSections,
    Clock clock,
    @Value("${lilimi.mail.purchase-document.claim-duration:PT5M}")
    Duration claimDuration,
    @Value("${lilimi.purchase-document.seller-details:Lilimi Studio}")
    String sellerDetails,
    @Value("${lilimi.purchase-document.footer-pl:}")
    String footerPl,
    @Value("${lilimi.purchase-document.footer-en:}")
    String footerEn
  ) {
    this.queue = queue;
    this.orders = orders;
    this.items = items;
    this.payments = payments;
    this.messages = messages;
    this.renderer = renderer;
    this.downloadSections = downloadSections;
    this.clock = clock;
    this.claimDuration = Objects.requireNonNull(claimDuration);

    if (claimDuration.isZero() || claimDuration.isNegative()) {
      throw new IllegalArgumentException(
        "Purchase document claim duration must be positive"
      );
    }
    this.sellerDetails = sellerDetails;
    this.footerPl = footerPl;
    this.footerEn = footerEn;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Optional<PreparedPurchaseDocument> prepare(Claim claim) {
    var entry = claim.entry();

    if (!queue.lockDeliveryClaim(
      entry.orderId(),
      claim.claimId(),
      clock.instant()
    )) {
      return Optional.empty();
    }

    var order = orders.findByIdForUpdate(entry.orderId())
      .orElseThrow();

    if (order.getStatus() == OrderStatus.CANCELLED) {
      queue.recordDeliveryFailure(
        entry.orderId(),
        claim.claimId(),
        false,
        clock.instant(),
        "ORDER_CANCELLED"
      );

      return Optional.empty();
    }

    byte[] pdf = entry.pdf();
    OrderConfirmationMessage message;

    if (pdf == null) {
      var orderItems =
        items.findByOrder_IdOrderByPositionAsc(entry.orderId());

      var payment = payments
        .findFirstByOrderIdAndStatusOrderByPaidAtDescIdDesc(
          entry.orderId(),
          PaymentAttemptStatus.SUCCEEDED
        )
        .orElseThrow(() -> new IllegalStateException(
          "Confirmed payment is missing"
        ));

      boolean polish = "pl".equals(order.getLanguage());
      String footer = polish ? footerPl : footerEn;

      String paymentMethod = PaymentMethodLabel.of(
        payment.getPaymentMethodType(),
        polish
      );

      var baseMessage = messages.createPurchaseEmail(
        order,
        orderItems,
        entry.paidAt(),
        entry.sandbox(),
        sellerDetails,
        footer,
        paymentMethod,
        ""
      );

      var data = messages.createPurchaseDocumentData(
        order,
        orderItems,
        entry.paidAt(),
        entry.sandbox(),
        sellerDetails,
        footer,
        paymentMethod
      );

      pdf = renderer.render(data);

      var section = downloadSections.create(order);

      message = new OrderConfirmationMessage(
        baseMessage.recipient(),
        baseMessage.subject(),
        appendDownloadSection(baseMessage.text(), section.text())
      );

      queue.saveDocument(
        entry.orderId(),
        message.recipient(),
        message.subject(),
        baseMessage.text(),
        message.text(),
        pdf,
        section.expiresAt()
      );
    } else {
      String text = entry.text();

      boolean hasDownloads =
        items.existsByOrder_IdAndKindAndDigitalPackageIdIsNotNull(
          entry.orderId(),
          "digital"
        );

      boolean needsFreshLink = hasDownloads
        && (
        entry.downloadExpiresAt() == null
          || !entry.downloadExpiresAt().isAfter(
          clock.instant().plus(Duration.ofMinutes(5))
        )
      );

      if (needsFreshLink) {
        String baseText = entry.baseText() == null
          ? entry.text()
          : entry.baseText();

        var section = downloadSections.create(order);

        text = appendDownloadSection(baseText, section.text());

        queue.refreshDownloadMessage(
          entry.orderId(),
          baseText,
          text,
          section.expiresAt()
        );
      }

      message = new OrderConfirmationMessage(
        entry.recipient(),
        entry.subject(),
        text
      );
    }

    var now = clock.instant();

    queue.renewDeliveryClaim(
      entry.orderId(),
      claim.claimId(),
      now,
      now.plus(claimDuration)
    );

    return Optional.of(new PreparedPurchaseDocument(
      entry.orderId(),
      claim.claimId(),
      entry.attempts(),
      message,
      pdf
    ));
  }

  private static String appendDownloadSection(
    String baseText,
    String section
  ) {
    if (section == null || section.isBlank()) {
      return baseText;
    }

    return baseText.stripTrailing()
      + "\n\n"
      + section.strip()
      + "\n";
  }
}
