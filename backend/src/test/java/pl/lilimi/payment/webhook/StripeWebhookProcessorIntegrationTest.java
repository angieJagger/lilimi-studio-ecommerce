package pl.lilimi.payment.webhook;

import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.DigitalPackageTestData;
import pl.lilimi.order.domain.OrderItem;
import pl.lilimi.order.persistence.OrderItemRepository;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.domain.OrderContact;
import pl.lilimi.order.domain.OrderDelivery;
import pl.lilimi.order.domain.OrderStatus;
import pl.lilimi.order.api.admin.ChangeOrderStatusRequest;
import pl.lilimi.order.application.admin.AdminOrderStatusService;
import pl.lilimi.order.application.OrderStockReservationService;
import pl.lilimi.order.application.PurchaseDocumentProcessor;
import pl.lilimi.order.application.PurchaseDocumentMailService;
import pl.lilimi.order.application.OrderConfirmationMessage;
import pl.lilimi.order.application.PurchaseDocumentClaimService;
import pl.lilimi.order.application.PurchaseDocumentDeliveryResultService;
import pl.lilimi.order.persistence.PurchaseDocumentRepository;
import pl.lilimi.payment.stripe.PaymentMethodLookupWorker;
import pl.lilimi.payment.stripe.StripePaymentMethodGateway;
import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.domain.PaymentAttemptStatus;
import pl.lilimi.payment.cancellation.CheckoutExpirationQueue;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;
import pl.lilimi.order.persistence.OrderRepository;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;

import org.mockito.Mockito;
import org.mockito.ArgumentMatchers;
import org.mockito.ArgumentCaptor;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

import com.stripe.Stripe;
import com.stripe.exception.InvalidRequestException;
import com.stripe.model.Event;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
  "lilimi.payments.stripe.enabled=false",
  "lilimi.mail.order-confirmation.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class StripeWebhookProcessorIntegrationTest {

  @Autowired
  private PurchaseDocumentProcessor purchaseProcessor;

  @Autowired
  private PurchaseDocumentClaimService purchaseClaims;

  @MockitoBean
  private PurchaseDocumentMailService purchaseMail;

  @MockitoSpyBean
  private PurchaseDocumentDeliveryResultService purchaseDeliveryResults;

  private static final String SECRET =
    "whsec_processor_integration_test";

  @Autowired
  private StripeWebhookProcessor processor;

  @Autowired
  private PaymentAttemptRepository attempts;

  @Autowired
  private OrderRepository orders;

  @Autowired
  private JdbcTemplate jdbc;
  @Autowired
  private AdminOrderStatusService orderStatus;
  @Autowired
  private CheckoutExpirationQueue expirationQueue;
  @Autowired
  private OrderItemRepository items;

  @Autowired
  private OrderStockReservationService stockReservations;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Autowired
  private Clock clock;

  @Autowired
  private PurchaseDocumentRepository purchaseDocuments;

  @Autowired
  private DataSource dataSource;

  private final List<String> eventIds = new ArrayList<>();

  private UUID orderId;
  private UUID attemptId;
  private String sessionId;
  private UUID packageId;
  private Instant expiresAt;

  @BeforeEach
  void setUp() {
    var order = orders.saveAndFlush(
      new Order(
        "en",
        new OrderContact(
          "Anna Kowalska",
          "customer@example.com",
          null
        ),
        OrderDelivery.digital(),
        2900,
        0
      )
    );

    orderId = order.getId();
    sessionId = "cs_test_" + UUID.randomUUID();
    expiresAt = Instant.now().plusSeconds(1800);

    var attempt = attempts.saveAndFlush(
      new PaymentAttempt(
        orderId,
        UUID.randomUUID(),
        2900,
        "PLN",
        false,
        Instant.now().minusSeconds(60)
      )
    );

    attemptId = attempt.getId();
  }

  @AfterEach
  void cleanUp() {
    for (String eventId : eventIds) {
      jdbc.update(
        "DELETE FROM stripe_webhook_events WHERE event_id = ?",
        eventId
      );
    }

    if (orderId != null) {

      jdbc.update(
        "DELETE FROM digital_download_emails WHERE order_id = ?",
        orderId
      );

      jdbc.update(
        "DELETE FROM digital_download_tokens WHERE order_id = ?",
        orderId
      );

      jdbc.update(
        "DELETE FROM order_items WHERE order_id = ?",
        orderId
      );

      jdbc.update(
        """
        DELETE FROM checkout_expiration_tasks
        WHERE payment_attempt_id IN (
          SELECT id
          FROM order_payment_attempts
          WHERE order_id = ?
        )
        """,
        orderId
      );

      jdbc.update(
        "DELETE FROM order_payment_attempts WHERE order_id = ?",
        orderId
      );
      jdbc.update(
        "DELETE FROM orders WHERE id = ?",
        orderId
      );
    }

    if (packageId != null) {
      jdbc.update(
        "DELETE FROM digital_product_packages WHERE id = ?",
        packageId
      );
    }
  }

  @Test
  void shouldConfirmPaymentBeforeCheckoutResponseIsSaved()
    throws Exception {

    var event = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_test_confirmed"
    );

    processor.process(event);

    var saved = savedAttempt();

    assertThat(saved.getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(saved.getStripeCheckoutSessionId())
      .isEqualTo(sessionId);
    assertThat(saved.getStripePaymentIntentId())
      .isEqualTo("pi_test_confirmed");
    assertThat(saved.getPaidAt())
      .isEqualTo(Instant.ofEpochSecond(event.getCreated()));
    assertThat(eventCount(event.getId())).isEqualTo(1L);
  }

  @Test
  void shouldConfirmPaymentUsingConfiguredWebhookApiVersion()
    throws Exception {

    String webhookApiVersion = "2026-09-30.endive";

    var event = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_test_api_compatibility",
      webhookApiVersion
    );

    assertThat(event.getApiVersion())
      .isEqualTo(webhookApiVersion);

    processor.process(event);

    var saved = savedAttempt();

    assertThat(saved.getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(saved.getStripeCheckoutSessionId())
      .isEqualTo(sessionId);
    assertThat(saved.getStripePaymentIntentId())
      .isEqualTo("pi_test_api_compatibility");
    assertThat(saved.getPaidAt())
      .isEqualTo(Instant.ofEpochSecond(event.getCreated()));
    assertThat(eventCount(event.getId())).isEqualTo(1L);
  }

  @Test
  void shouldIgnoreRepeatedEvent() throws Exception {
    var event = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_test_duplicate"
    );

    processor.process(event);
    long firstVersion = savedAttempt().getVersion();

    processor.process(event);

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(savedAttempt().getVersion())
      .isEqualTo(firstVersion);
    assertThat(eventCount(event.getId())).isEqualTo(1L);
  }

  @Test
  void shouldKeepUnpaidCompletedSessionPending()
    throws Exception {

    var event = event(
      "checkout.session.completed",
      "complete",
      "unpaid",
      2900,
      null
    );

    processor.process(event);

    var saved = savedAttempt();

    assertThat(saved.getStatus())
      .isEqualTo(PaymentAttemptStatus.PENDING);
    assertThat(saved.getPaidAt()).isNull();
    assertThat(saved.getStripePaymentIntentId()).isNull();
    assertThat(eventCount(event.getId())).isEqualTo(1L);
  }

  @Test
  void shouldAcceptLateSuccessAfterExpiration()
    throws Exception {

    processor.process(event(
      "checkout.session.expired",
      "expired",
      "unpaid",
      2900,
      null
    ));

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.EXPIRED);

    processor.process(event(
      "checkout.session.async_payment_succeeded",
      "complete",
      "paid",
      2900,
      "pi_test_late"
    ));

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(savedAttempt().getStripePaymentIntentId())
      .isEqualTo("pi_test_late");
  }

  @Test
  void shouldRejectIncorrectAmountWithoutSavingEvent()
    throws Exception {

    var event = event(
      "checkout.session.completed",
      "complete",
      "paid",
      100,
      "pi_test_wrong_amount"
    );

    assertInvalid(event);

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.CREATED);
    assertThat(eventCount(event.getId())).isZero();
  }

  @Test
  void shouldRollBackEventAndSessionWhenPaymentIntentIsMissing()
    throws Exception {

    var event = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      null
    );

    // Processing inserts the event and attaches the session,
    // then fails because the payment intent is missing.
    assertInvalid(event);

    var saved = savedAttempt();

    assertThat(saved.getStatus())
      .isEqualTo(PaymentAttemptStatus.CREATED);
    assertThat(saved.getStripeCheckoutSessionId()).isNull();
    assertThat(saved.getPaidAt()).isNull();
    assertThat(eventCount(event.getId())).isZero();

    // The failed event must not be treated as processed.
    assertInvalid(event);
    assertThat(eventCount(event.getId())).isZero();
  }

  @Test
  void shouldFlagPaymentConfirmedAfterOrderCancellation()
    throws Exception {

    var order = orders.findById(orderId).orElseThrow();

    orderStatus.changeStatus(
      orderId,
      new ChangeOrderStatusRequest(
        "cancelled",
        order.getVersion()
      )
    );

    var paidEvent = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_test_after_cancellation"
    );

    processor.process(paidEvent);
    processor.process(paidEvent);

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);

    assertThat(orders.findById(orderId).orElseThrow()
      .getStatus()).isEqualTo(OrderStatus.CANCELLED);

    assertThat(jdbc.queryForObject(
      """
      SELECT status
      FROM checkout_expiration_tasks
      WHERE payment_attempt_id = ?
      """,
      String.class,
      attemptId
    )).isEqualTo("needs_review");

    assertThat(jdbc.queryForObject(
      """
      SELECT last_error_code
      FROM checkout_expiration_tasks
      WHERE payment_attempt_id = ?
      """,
      String.class,
      attemptId
    )).isEqualTo("PAYMENT_AFTER_CANCELLATION");

    assertThat(eventCount(paidEvent.getId())).isEqualTo(1L);
  }

  @Test
  void shouldReopenCompletedExpirationTaskForLatePayment()
    throws Exception {

    var order = orders.findById(orderId).orElseThrow();

    orderStatus.changeStatus(
      orderId,
      new ChangeOrderStatusRequest(
        "cancelled",
        order.getVersion()
      )
    );

    processor.process(event(
      "checkout.session.expired",
      "expired",
      "unpaid",
      2900,
      null
    ));

    var claim = expirationQueue.claimNext(Instant.now())
      .orElseThrow();

    assertThat(expirationQueue.complete(
      claim,
      Instant.now()
    )).isTrue();

    processor.process(event(
      "checkout.session.async_payment_succeeded",
      "complete",
      "paid",
      2900,
      "pi_test_late_after_cancellation"
    ));

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);

    assertThat(jdbc.queryForObject(
      """
      SELECT status
      FROM checkout_expiration_tasks
      WHERE payment_attempt_id = ?
      """,
      String.class,
      attemptId
    )).isEqualTo("needs_review");

    assertThat(jdbc.queryForObject(
      """
      SELECT last_error_code
      FROM checkout_expiration_tasks
      WHERE payment_attempt_id = ?
      """,
      String.class,
      attemptId
    )).isEqualTo("PAYMENT_AFTER_CANCELLATION");
  }

  @Test
  void shouldDeliverDownloadsWhenPaymentWebhookArrivesDuringReservationExpiration() throws Exception {
    addDigitalItemWithPackage();
    var cutoff = Instant.now();
    stockReservations.processDueOrder(orderId, cutoff);

    var expiring = orders.findById(orderId).orElseThrow();
    assertThat(expiring.getStatus()).isEqualTo(OrderStatus.NEW);
    assertThat(expiring.isReservationExpirationRequested()).isTrue();

    processor.process(event(
      "checkout.session.completed", "complete", "paid", 2900, "pi_test_expiration_race"
    ));
    stockReservations.processDueOrder(orderId, cutoff);

    assertThat(orders.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.NEW);
    assertThat(savedAttempt().getStatus()).isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(jdbc.queryForObject(
      "SELECT count(*) FROM digital_download_emails WHERE order_id = ?", Long.class, orderId
    )).isZero();
  }

  @Test
  void shouldSendDownloadLinkAndPdfTogetherWithoutSeparateEmail()
    throws Exception {

    addDigitalItemWithPackage();

    var paid = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_test_combined_purchase_email"
    );

    processor.process(paid);
    processor.process(paid);

    assertThat(jdbc.queryForObject("""
      SELECT count(*)
      FROM digital_download_emails
      WHERE order_id = ?
      """,
      Long.class,
      orderId
    )).isZero();

    completePaymentMethodLookup();

    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();

    var message = ArgumentCaptor.forClass(
      OrderConfirmationMessage.class
    );
    var pdf = ArgumentCaptor.forClass(byte[].class);

    Mockito.verify(purchaseMail, Mockito.times(1)).send(
      ArgumentMatchers.eq(orderId),
      message.capture(),
      pdf.capture()
    );

    assertThat(message.getValue().recipient())
      .isEqualTo("customer@example.com");

    assertThat(message.getValue().text()).contains(
      "YOUR DOWNLOADS",
      "/en/downloads#token=",
      "This link is valid until:",
      "Payment method: Card"
    );

    assertThat(pdf.getValue())
      .startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));

    assertThat(jdbc.queryForObject("""
      SELECT count(*)
      FROM digital_download_emails
      WHERE order_id = ?
      """,
      Long.class,
      orderId
    )).isZero();
  }

  @Test
  void shouldNotQueueDownloadEmailWithoutAssignedPackage()
    throws Exception {

    var event = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_test_without_package"
    );

    processor.process(event);

    Long count = jdbc.queryForObject(
      """
      SELECT COUNT(*)
      FROM digital_download_emails
      WHERE order_id = ?
      """,
      Long.class,
      orderId
    );

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(count).isZero();
  }


  @Test
  void purchaseDocumentIsQueuedOnceForRepeatedSuccessfulEvents()
    throws Exception {

    var paid = event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_document"
    );

    processor.process(paid);
    processor.process(paid);
    processor.process(event(
      "checkout.session.async_payment_succeeded",
      "complete",
      "paid",
      2900,
      "pi_document"
    ));

    // Delivery is queued before payment method lookup completes.
    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(savedAttempt().getPaymentMethodType()).isNull();
    assertThat(documentCount()).isEqualTo(1L);

    completePaymentMethodLookup();
    completePaymentMethodLookup();

    assertThat(documentCount()).isEqualTo(1);

    assertThat(jdbc.queryForObject(
      "SELECT sandbox FROM purchase_documents WHERE order_id = ?",
      Boolean.class,
      orderId
    )).isTrue();
  }

  @Test
  void shouldNotScheduleAnotherLookupAfterFiveFailures()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_method_lookup_exhausted"
    ));

    var gateway = Mockito.mock(StripePaymentMethodGateway.class);

    Mockito.when(gateway.fetch(ArgumentMatchers.any()))
      .thenThrow(new IllegalStateException(
        "Simulated payment method lookup failure"
      ));

    var worker = new PaymentMethodLookupWorker(
      attempts,
      gateway,
      clock,
      transactionManager,
      orders
    );

    for (int i = 0; i < 6; i++) {
      worker.processAttempt(attemptId);
    }

    var attempt = savedAttempt();

    assertThat(attempt.getPaymentMethodLookupAttempts())
      .isEqualTo(5);

    assertThat(attempt.getPaymentMethodLookupNextAt())
      .isNull();

    assertThat(attempt.getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);

    Mockito.verify(gateway, Mockito.times(5))
      .fetch(ArgumentMatchers.any());
  }

  @Test
  void shouldDeliverPurchaseWhenPaymentMethodLookupFails()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_method_lookup_failure"
    ));

    assertThat(documentCount()).isEqualTo(1L);

    var gateway = Mockito.mock(StripePaymentMethodGateway.class);

    Mockito.when(gateway.fetch(ArgumentMatchers.any()))
      .thenThrow(new IllegalStateException(
        "Simulated payment method lookup failure"
      ));

    var worker = new PaymentMethodLookupWorker(
      attempts,
      gateway,
      clock,
      transactionManager,
      orders
    );

    worker.processAttempt(attemptId);

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(savedAttempt().getPaymentMethodType()).isNull();
    assertThat(savedAttempt().getPaymentMethodLookupAttempts())
      .isEqualTo(1);

    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();

    var capturedMessage = ArgumentCaptor.forClass(
      OrderConfirmationMessage.class
    );
    var capturedPdf = ArgumentCaptor.forClass(byte[].class);

    Mockito.verify(purchaseMail).send(
      ArgumentMatchers.eq(orderId),
      capturedMessage.capture(),
      capturedPdf.capture()
    );

    assertThat(capturedMessage.getValue().text())
      .contains(
        "Payment method details unavailable",
        "YOUR DOWNLOADS",
        "/en/downloads#token="
      );

    try (var document = Loader.loadPDF(capturedPdf.getValue())) {
      var text = new PDFTextStripper().getText(document);

      assertThat(text)
        .contains(
          "Payment method details unavailable",
          orderId.toString()
        );
    }

    assertThat(jdbc.queryForObject(
      "SELECT status FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    )).isEqualTo("sent");

    assertThat(jdbc.queryForObject("""
        SELECT count(*)
        FROM digital_download_tokens
        WHERE order_id = ?
        """,
      Long.class,
      orderId
    )).isEqualTo(1L);
  }

  @Test
  void unpaidAndInvalidEventsDoNotQueuePurchaseDocuments() throws Exception {
    processor.process(event("checkout.session.completed", "complete", "unpaid", 2900, null));
    assertThat(documentCount()).isZero();
    assertInvalid(event("checkout.session.completed", "complete", "paid", 3000, "pi_wrong"));
    assertThat(documentCount()).isZero();
  }

  @Test
  void paymentAfterCancellationDoesNotQueuePurchaseDocument() throws Exception {
    var order = orders.findById(orderId).orElseThrow();
    order.changeStatus(OrderStatus.CANCELLED);
    orders.saveAndFlush(order);
    processor.process(event("checkout.session.completed", "complete", "paid", 2900, "pi_cancelled_document"));
    assertThat(documentCount()).isZero();
  }

  @Test
  void documentSurvivesMailFailureAndRetrySendsIdenticalPdf() throws Exception {
    addDigitalItemWithPackage();
    processor.process(event("checkout.session.completed", "complete", "paid", 2900, "pi_pdf_retry"));
    completePaymentMethodLookup();
    Mockito.doThrow(new MailSendException("offline"))
      .doNothing().when(purchaseMail).send(ArgumentMatchers.any(),
        ArgumentMatchers.any(), ArgumentMatchers.any());

    assertThat(purchaseProcessor.processNext()).isTrue();
    var pdf = jdbc.queryForObject("SELECT pdf FROM purchase_documents WHERE order_id = ?", byte[].class, orderId);
    assertThat(pdf).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
    assertThat(jdbc.queryForObject("SELECT status FROM purchase_documents WHERE order_id = ?", String.class, orderId))
      .isEqualTo("pending");
    assertThat(savedAttempt().getStatus()).isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(purchaseProcessor.processNext()).isFalse();
    try (var document = Loader.loadPDF(pdf)) {
      var text = new PDFTextStripper().getText(document);
      assertThat(text).contains("TEST MODE", "Leśny smok", "29.00 PLN", orderId.toString());
    }
    jdbc.update("UPDATE order_items SET product_name = 'Later change' WHERE order_id = ?", orderId);
    jdbc.update("""
    UPDATE purchase_documents
    SET next_attempt_at = CURRENT_TIMESTAMP - INTERVAL '1 minute'
    WHERE order_id = ?
    """,
      orderId
    );
    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();
    var captured = ArgumentCaptor.forClass(byte[].class);
    Mockito.verify(purchaseMail, Mockito.times(2)).send(
      ArgumentMatchers.eq(orderId), ArgumentMatchers.any(), captured.capture());
    assertThat(captured.getAllValues().get(0)).isEqualTo(pdf);
    assertThat(captured.getAllValues().get(1)).isEqualTo(pdf);
    var messages = ArgumentCaptor.forClass(
      OrderConfirmationMessage.class
    );

    Mockito.verify(purchaseMail, Mockito.times(2)).send(
      ArgumentMatchers.eq(orderId),
      messages.capture(),
      ArgumentMatchers.any(byte[].class)
    );

    assertThat(messages.getAllValues().get(0).text())
      .contains("/en/downloads#token=");

    assertThat(messages.getAllValues().get(1))
      .isEqualTo(messages.getAllValues().get(0));

    assertThat(jdbc.queryForObject("""
    SELECT count(*)
    FROM digital_download_tokens
    WHERE order_id = ?
    """,
      Long.class,
      orderId
    )).isEqualTo(1L);
    assertThat(jdbc.queryForObject("SELECT status FROM purchase_documents WHERE order_id = ?", String.class, orderId))
      .isEqualTo("sent");
  }

  @Test
  void purchaseWorkerStopsAfterFiveFailures() throws Exception {
    addDigitalItemWithPackage();
    processor.process(event("checkout.session.completed", "complete", "paid", 2900, "pi_pdf_failed"));
    completePaymentMethodLookup();
    jdbc.update("UPDATE purchase_documents SET attempts = 4 WHERE order_id = ?", orderId);
    Mockito.doThrow(new MailSendException("offline"))
      .when(purchaseMail).send(ArgumentMatchers.any(), ArgumentMatchers.any(),
        ArgumentMatchers.any());
    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();
    assertThat(jdbc.queryForObject("SELECT status FROM purchase_documents WHERE order_id = ?", String.class, orderId))
      .isEqualTo("failed");
  }

  @Test
  void shouldCommitDocumentAndDownloadTokenBeforeSendingMail()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_committed_before_mail"
    ));

    completePaymentMethodLookup();

    Mockito.doAnswer(invocation -> {
      assertThat(
        TransactionSynchronizationManager.isActualTransactionActive()
      ).isFalse();

      byte[] attachment = invocation.getArgument(2);

      var verification =
        new TransactionTemplate(
          transactionManager
        );

      verification.setPropagationBehavior(
        TransactionDefinition.PROPAGATION_REQUIRES_NEW
      );
      verification.setReadOnly(true);

      verification.executeWithoutResult(status -> {
        var savedPdf = jdbc.queryForObject(
          "SELECT pdf FROM purchase_documents WHERE order_id = ?",
          byte[].class,
          orderId
        );

        assertThat(savedPdf).isEqualTo(attachment);

        assertThat(jdbc.queryForObject("""
            SELECT count(*)
            FROM digital_download_tokens
            WHERE order_id = ?
            """,
          Long.class,
          orderId
        )).isEqualTo(1L);

        assertThat(jdbc.queryForObject("""
            SELECT delivery_claim_id
            FROM purchase_documents
            WHERE order_id = ?
            """,
          UUID.class,
          orderId
        )).isNotNull();

        assertThat(jdbc.queryForObject("""
            SELECT status
            FROM purchase_documents
            WHERE order_id = ?
            """,
          String.class,
          orderId
        )).isEqualTo("pending");
      });

      return null;
    }).when(purchaseMail).send(
      ArgumentMatchers.eq(orderId),
      ArgumentMatchers.any(),
      ArgumentMatchers.any(byte[].class)
    );

    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();

    Mockito.verify(purchaseMail, Mockito.times(1)).send(
      ArgumentMatchers.eq(orderId),
      ArgumentMatchers.any(),
      ArgumentMatchers.any(byte[].class)
    );

    assertThat(jdbc.queryForObject(
      "SELECT status FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    )).isEqualTo("sent");
  }

  @Test
  void shouldReclaimExpiredDeliveryAndRejectStaleWorkerResults()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_claim_recovery"
    ));

    completePaymentMethodLookup();

    var firstClaim = purchaseClaims.claimNext().orElseThrow();

    assertThat(purchaseClaims.claimNext()).isEmpty();

    jdbc.update("""
        UPDATE purchase_documents
        SET delivery_claim_until =
          CURRENT_TIMESTAMP - INTERVAL '1 minute'
        WHERE order_id = ?
        """,
      orderId
    );

    var secondClaim = purchaseClaims.claimNext().orElseThrow();

    assertThat(secondClaim.entry().orderId()).isEqualTo(orderId);
    assertThat(secondClaim.claimId())
      .isNotEqualTo(firstClaim.claimId());

    var transaction =
      new TransactionTemplate(
        transactionManager
      );

    transaction.executeWithoutResult(status -> {
      assertThat(purchaseDocuments.markDeliverySent(
        orderId,
        firstClaim.claimId(),
        clock.instant()
      )).isFalse();

      assertThat(purchaseDocuments.recordDeliveryFailure(
        orderId,
        firstClaim.claimId(),
        false,
        clock.instant(),
        "SMTP_SEND_FAILED"
      )).isFalse();
    });

    assertThat(jdbc.queryForObject("""
        SELECT delivery_claim_id
        FROM purchase_documents
        WHERE order_id = ?
        """,
      UUID.class,
      orderId
    )).isEqualTo(secondClaim.claimId());

    assertThat(jdbc.queryForObject("""
        SELECT status
        FROM purchase_documents
        WHERE order_id = ?
        """,
      String.class,
      orderId
    )).isEqualTo("pending");

    assertThat(jdbc.queryForObject("""
        SELECT attempts
        FROM purchase_documents
        WHERE order_id = ?
        """,
      Integer.class,
      orderId
    )).isZero();

    Mockito.verifyNoInteractions(purchaseMail);
  }

  @Test
  void concurrentPurchaseWorkerSkipsLockedDocument() throws Exception {
    addDigitalItemWithPackage();
    processor.process(event("checkout.session.completed", "complete", "paid", 2900, "pi_pdf_lock"));
    completePaymentMethodLookup();
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    Mockito.doAnswer(invocation -> {
      started.countDown();
      if (!release.await(20, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Timed out waiting for mail simulation");
      }
      return null;
    }).when(purchaseMail).send(ArgumentMatchers.any(), ArgumentMatchers.any(),
      ArgumentMatchers.any());
    try (var executor = Executors.newFixedThreadPool(2)) {
      try {
        var first = executor.submit(() -> purchaseProcessor.processNext());
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(executor.submit(() -> purchaseProcessor.processNext())
          .get(10, TimeUnit.SECONDS)).isFalse();
        release.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
      } finally {
        release.countDown();
      }
    }
    Mockito.verify(purchaseMail).send(ArgumentMatchers.eq(orderId),
      ArgumentMatchers.any(), ArgumentMatchers.any());
  }

  @Test
  void shouldRenewStaleDownloadLinkWithoutChangingPdfSnapshot()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_link_renewal"
    ));

    completePaymentMethodLookup();

    Mockito.doThrow(new MailSendException("offline"))
      .doNothing()
      .when(purchaseMail)
      .send(
        ArgumentMatchers.any(),
        ArgumentMatchers.any(),
        ArgumentMatchers.any()
      );

    assertThat(purchaseProcessor.processNext()).isTrue();

    var originalPdf = jdbc.queryForObject(
      "SELECT pdf FROM purchase_documents WHERE order_id = ?",
      byte[].class,
      orderId
    );

    var originalText = jdbc.queryForObject(
      "SELECT document_text FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    );

    // Simulate a saved message whose download link needs renewal.
    jdbc.update("""
      UPDATE purchase_documents
      SET download_expires_at =
            CURRENT_TIMESTAMP - INTERVAL '1 minute',
          next_attempt_at =
            CURRENT_TIMESTAMP - INTERVAL '1 minute'
      WHERE order_id = ?
      """,
      orderId
    );

    jdbc.update("""
      UPDATE order_items
      SET product_name = 'Later product change'
      WHERE order_id = ?
      """,
      orderId
    );

    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();

    var messages = ArgumentCaptor.forClass(
      OrderConfirmationMessage.class
    );
    var attachments = ArgumentCaptor.forClass(byte[].class);

    Mockito.verify(purchaseMail, Mockito.times(2)).send(
      ArgumentMatchers.eq(orderId),
      messages.capture(),
      attachments.capture()
    );

    assertThat(attachments.getAllValues().get(0))
      .isEqualTo(originalPdf);
    assertThat(attachments.getAllValues().get(1))
      .isEqualTo(originalPdf);

    String renewedText = messages.getAllValues().get(1).text();

    assertThat(renewedText)
      .isNotEqualTo(originalText)
      .contains("Leśny smok", "/en/downloads#token=")
      .doesNotContain("Later product change");

    var linkPattern = java.util.regex.Pattern.compile(
      "/en/downloads#token=[A-Za-z0-9_-]{43}"
    );

    var originalLink = linkPattern.matcher(originalText);
    var renewedLink = linkPattern.matcher(renewedText);

    assertThat(originalLink.find()).isTrue();
    assertThat(renewedLink.find()).isTrue();
    assertThat(renewedLink.group())
      .isNotEqualTo(originalLink.group());
    assertThat(renewedLink.find()).isFalse();

    assertThat(jdbc.queryForObject("""
      SELECT count(*)
      FROM digital_download_tokens
      WHERE order_id = ?
      """,
      Long.class,
      orderId
    )).isEqualTo(2L);

    assertThat(jdbc.queryForObject("""
      SELECT status
      FROM purchase_documents
      WHERE order_id = ?
      """,
      String.class,
      orderId
    )).isEqualTo("sent");
  }

  @Test
  void shouldKeepCommittedDownloadAfterDeliveryResultFailure()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_delivery_result_failure"
    ));

    completePaymentMethodLookup();

    Mockito.doThrow(
        new IllegalStateException("Simulated result persistence failure")
      )
      .doCallRealMethod()
      .when(purchaseDeliveryResults)
      .markSent(
        ArgumentMatchers.eq(orderId),
        ArgumentMatchers.any(UUID.class)
      );

    assertThatThrownBy(() -> purchaseProcessor.processNext())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Simulated result persistence failure");

    var savedPdf = jdbc.queryForObject(
      "SELECT pdf FROM purchase_documents WHERE order_id = ?",
      byte[].class,
      orderId
    );

    assertThat(savedPdf).isNotNull();

    assertThat(jdbc.queryForObject("""
        SELECT count(*)
        FROM digital_download_tokens
        WHERE order_id = ?
        """,
      Long.class,
      orderId
    )).isEqualTo(1L);

    assertThat(jdbc.queryForObject(
      "SELECT status FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    )).isEqualTo("pending");

    assertThat(purchaseProcessor.processNext()).isFalse();

    jdbc.update("""
        UPDATE purchase_documents
        SET delivery_claim_until =
          CURRENT_TIMESTAMP - INTERVAL '1 minute'
        WHERE order_id = ?
        """,
      orderId
    );

    assertThat(purchaseProcessor.processNext()).isTrue();
    assertThat(purchaseProcessor.processNext()).isFalse();

    var capturedMessages = ArgumentCaptor.forClass(
      OrderConfirmationMessage.class
    );
    var capturedPdfs = ArgumentCaptor.forClass(byte[].class);

    Mockito.verify(purchaseMail, Mockito.times(2)).send(
      ArgumentMatchers.eq(orderId),
      capturedMessages.capture(),
      capturedPdfs.capture()
    );

    assertThat(capturedMessages.getAllValues().get(1))
      .isEqualTo(capturedMessages.getAllValues().get(0));

    assertThat(capturedPdfs.getAllValues().get(0))
      .isEqualTo(savedPdf);

    assertThat(capturedPdfs.getAllValues().get(1))
      .isEqualTo(savedPdf);

    assertThat(jdbc.queryForObject("""
        SELECT count(*)
        FROM digital_download_tokens
        WHERE order_id = ?
        """,
      Long.class,
      orderId
    )).isEqualTo(1L);

    assertThat(jdbc.queryForObject(
      "SELECT status FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    )).isEqualTo("sent");
  }

  @Test
  void shouldRecoverPurchaseWaitingForPaymentMethodWithoutDuplicates()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_migration_recovery"
    ));

    assertThat(savedAttempt().getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);
    assertThat(savedAttempt().getPaymentMethodType()).isNull();
    assertThat(savedAttempt().getPaymentMethodLookupAttempts())
      .isZero();

    // Simulate an order paid before delivery was queued by the webhook.
    jdbc.update(
      "DELETE FROM purchase_documents WHERE order_id = ?",
      orderId
    );

    assertThat(documentCount()).isZero();

    var migration = new ResourceDatabasePopulator(
      new ClassPathResource(
        "db/migration/"
          + "V59__queue_purchases_waiting_for_payment_method.sql"
      )
    );

    migration.execute(dataSource);

    assertThat(documentCount()).isEqualTo(1L);

    assertThat(jdbc.queryForObject(
      "SELECT status FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    )).isEqualTo("pending");

    assertThat(jdbc.queryForObject(
      "SELECT sandbox FROM purchase_documents WHERE order_id = ?",
      Boolean.class,
      orderId
    )).isTrue();

    migration.execute(dataSource);

    assertThat(documentCount()).isEqualTo(1L);

    Mockito.verifyNoInteractions(purchaseMail);
  }

  @Test
  void shouldNotRequeueFailedDocumentsOrCancelledOrders()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_pdf_migration_exclusions"
    ));

    jdbc.update("""
        UPDATE purchase_documents
        SET status = 'failed',
            attempts = 5,
            last_error_code = 'DOCUMENT_GENERATION_FAILED'
        WHERE order_id = ?
        """,
      orderId
    );

    var migration = new ResourceDatabasePopulator(
      new ClassPathResource(
        "db/migration/"
          + "V59__queue_purchases_waiting_for_payment_method.sql"
      )
    );

    migration.execute(dataSource);

    assertThat(documentCount()).isEqualTo(1L);

    assertThat(jdbc.queryForObject(
      "SELECT status FROM purchase_documents WHERE order_id = ?",
      String.class,
      orderId
    )).isEqualTo("failed");

    assertThat(jdbc.queryForObject(
      "SELECT attempts FROM purchase_documents WHERE order_id = ?",
      Integer.class,
      orderId
    )).isEqualTo(5);

    jdbc.update(
      "DELETE FROM purchase_documents WHERE order_id = ?",
      orderId
    );

    // Simulate a cancelled order whose payment was confirmed later.
    jdbc.update(
      "UPDATE orders SET status = 'cancelled' WHERE id = ?",
      orderId
    );

    migration.execute(dataSource);

    assertThat(documentCount()).isZero();

    Mockito.verifyNoInteractions(purchaseMail);
  }

  private long documentCount() {
    return jdbc.queryForObject("SELECT count(*) FROM purchase_documents WHERE order_id = ?", Long.class, orderId);
  }

  private void addDigitalItemWithPackage() {
    packageId = DigitalPackageTestData.createHistoricalPackage(
      jdbc,
      "pattern-001"
    );

    var order = orders.findById(orderId).orElseThrow();

    items.saveAndFlush(OrderItem.digital(
      order,
      1,
      "pattern-001",
      "Leśny smok",
      packageId,
      2900
    ));
  }

  private void assertInvalid(Event event) {
    assertThatThrownBy(() -> processor.process(event))
      .isInstanceOfSatisfying(
        ResponseStatusException.class,
        exception -> {
          assertThat(exception.getStatusCode().value())
            .isEqualTo(400);
          assertThat(exception.getReason())
            .isEqualTo("STRIPE_WEBHOOK_DATA_INVALID");
        }
      );
  }

  private PaymentAttempt savedAttempt() {
    return attempts.findById(attemptId).orElseThrow();
  }

  private long eventCount(String eventId) {
    return jdbc.queryForObject(
      """
      SELECT COUNT(*)
      FROM stripe_webhook_events
      WHERE event_id = ?
      """,
      Long.class,
      eventId
    );
  }

  private Event event(
    String type,
    String sessionStatus,
    String paymentStatus,
    long amount,
    String paymentIntent
  ) throws Exception {
    return event(
      type,
      sessionStatus,
      paymentStatus,
      amount,
      paymentIntent,
      Stripe.API_VERSION
    );
  }

  private Event event(
    String type,
    String sessionStatus,
    String paymentStatus,
    long amount,
    String paymentIntent,
    String apiVersion
  ) throws Exception {
    String eventId = "evt_" + UUID.randomUUID();
    eventIds.add(eventId);

    long timestamp = Instant.now().getEpochSecond();

    String intentJson = paymentIntent == null
      ? "null"
      : "\"" + paymentIntent + "\"";

    String payload = """
      {
        "id": "%s",
        "object": "event",
        "api_version": "%s",
        "created": %d,
        "livemode": false,
        "type": "%s",
        "data": {
          "object": {
            "id": "%s",
            "object": "checkout.session",
            "livemode": false,
            "mode": "payment",
            "status": "%s",
            "payment_status": "%s",
            "client_reference_id": "%s",
            "amount_total": %d,
            "currency": "pln",
            "expires_at": %d,
            "payment_intent": %s,
            "metadata": {
              "order_id": "%s",
              "payment_attempt_id": "%s"
            }
          }
        }
      }
      """.formatted(
      eventId,
      apiVersion,
      timestamp,
      type,
      sessionId,
      sessionStatus,
      paymentStatus,
      attemptId,
      amount,
      expiresAt.getEpochSecond(),
      intentJson,
      orderId,
      attemptId
    );

    var mac = Mac.getInstance("HmacSHA256");

    mac.init(new SecretKeySpec(
      SECRET.getBytes(StandardCharsets.UTF_8),
      "HmacSHA256"
    ));

    byte[] digest = mac.doFinal(
      (timestamp + "." + payload)
        .getBytes(StandardCharsets.UTF_8)
    );

    String signature = "t=" + timestamp
      + ",v1="
      + HexFormat.of().formatHex(digest);

    return new StripeWebhookVerifier(SECRET)
      .verify(payload, signature);
  }

  private void completePaymentMethodLookup() throws Exception {
    var gateway = Mockito.mock(
      StripePaymentMethodGateway.class
    );

    Mockito.when(gateway.fetch(ArgumentMatchers.any()))
      .thenReturn("card");

    var worker =
      new PaymentMethodLookupWorker(
        attempts,
        gateway,
        clock,
        transactionManager,
        orders
      );

    worker.processAttempt(attemptId);

    assertThat(savedAttempt().getPaymentMethodType())
      .isEqualTo("card");
  }

  @Test
  void shouldNotRetryPaymentMethodLookupForMissingResource()
    throws Exception {

    addDigitalItemWithPackage();

    processor.process(event(
      "checkout.session.completed",
      "complete",
      "paid",
      2900,
      "pi_method_lookup_missing"
    ));

    var gateway = Mockito.mock(StripePaymentMethodGateway.class);
    var exception = Mockito.mock(InvalidRequestException.class);

    Mockito.when(exception.getStatusCode()).thenReturn(404);

    Mockito.when(gateway.fetch(ArgumentMatchers.any()))
      .thenThrow(exception);

    var worker = new PaymentMethodLookupWorker(
      attempts,
      gateway,
      clock,
      transactionManager,
      orders
    );

    worker.processAttempt(attemptId);
    worker.processAttempt(attemptId);

    var attempt = savedAttempt();

    assertThat(attempt.getPaymentMethodLookupAttempts())
      .isEqualTo(1);

    assertThat(attempt.getPaymentMethodLookupNextAt())
      .isNull();

    assertThat(attempt.getStatus())
      .isEqualTo(PaymentAttemptStatus.SUCCEEDED);

    assertThat(attempt.isPaymentMethodLookupPermanentlyFailed())
      .isTrue();

    Mockito.verify(gateway, Mockito.times(1))
      .fetch(ArgumentMatchers.any());
  }
}
