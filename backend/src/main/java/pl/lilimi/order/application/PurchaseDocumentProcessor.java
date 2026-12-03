package pl.lilimi.order.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.order.domain.OrderStatus;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.order.persistence.OrderItemRepository;
import pl.lilimi.order.persistence.PurchaseDocumentRepository;
import pl.lilimi.payment.domain.PaymentAttemptStatus;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Service
public class PurchaseDocumentProcessor {
  private static final Logger log = LoggerFactory.getLogger(PurchaseDocumentProcessor.class);
  private static final List<Duration> RETRY_DELAYS = List.of(
    Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofHours(1));
  private final PurchaseDocumentRepository queue;
  private final OrderRepository orders;
  private final OrderItemRepository items;
  private final OrderConfirmationMessageFactory messages;
  private final PurchaseDocumentPdf renderer;
  private final PurchaseDocumentMailService mail;
  private final Clock clock;
  private final String sellerDetails;
  private final String footerPl;
  private final String footerEn;
  private final PaymentAttemptRepository payments;
  private final PurchaseDownloadSectionFactory downloadSections;

  public PurchaseDocumentProcessor(PurchaseDocumentRepository queue, OrderRepository orders,
    OrderItemRepository items, OrderConfirmationMessageFactory messages,
    PurchaseDocumentPdf renderer, PurchaseDocumentMailService mail, Clock clock,
    @Value("${lilimi.purchase-document.seller-details:Lilimi Studio}") String sellerDetails,
    @Value("${lilimi.purchase-document.footer-pl:}") String footerPl,
    @Value("${lilimi.purchase-document.footer-en:}") String footerEn, PaymentAttemptRepository payments, PurchaseDownloadSectionFactory downloadSections) {
    this.queue = queue;
    this.orders = orders;
    this.items = items;
    this.messages = messages;
    this.renderer = renderer;
    this.mail = mail;
    this.clock = clock;
    this.sellerDetails = sellerDetails;
    this.footerPl = footerPl;
    this.footerEn = footerEn;
    this.payments = payments;
    this.downloadSections = downloadSections;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean processNext() {
    var pending = queue.lockNext(clock.instant());

    if (pending.isEmpty()) {
      return false;
    }

    var entry = pending.orElseThrow();

    var order = orders.findByIdForUpdate(entry.orderId())
      .orElseThrow();

    if (order.getStatus() == OrderStatus.CANCELLED) {
      queue.recordFailure(
        entry.orderId(),
        false,
        clock.instant(),
        "ORDER_CANCELLED"
      );
      return true;
    }

    String errorCode = "DOCUMENT_GENERATION_FAILED";

    try {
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
        String text = appendDownloadSection(
          baseMessage.text(),
          section.text()
        );

        message = new OrderConfirmationMessage(
          baseMessage.recipient(),
          baseMessage.subject(),
          text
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

      errorCode = "SMTP_SEND_FAILED";
      mail.send(entry.orderId(), message, pdf);
    } catch (RuntimeException exception) {
      boolean retry = entry.attempts() < RETRY_DELAYS.size();

      var next = retry
        ? clock.instant().plus(RETRY_DELAYS.get(entry.attempts()))
        : clock.instant();

      queue.recordFailure(
        entry.orderId(),
        retry,
        next,
        errorCode
      );

      log.warn(
        "Purchase document failed: orderId={}, code={}, retry={}",
        entry.orderId(),
        errorCode,
        retry
      );

      return true;
    }

    queue.markSent(entry.orderId(), clock.instant());
    return true;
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
