package pl.lilimi.inquiry;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.transaction.TestTransaction;

import pl.lilimi.inquiry.application.InquiryConfirmationRequested;
import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.inquiry.api.CreateInquiryRequest;
import pl.lilimi.inquiry.application.InquiryProductUnavailableException;
import pl.lilimi.inquiry.application.ProjectInquiryService;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
  "lilimi.mail.inquiry-confirmation.enabled=true",
  "lilimi.mail.inquiry-confirmation.recipient-limit-per-hour=3",
  "lilimi.notifications.admin.email.enabled=true",
  "lilimi.notifications.admin.email.recipient=admin@example.com"
})
@Import(PostgresTestConfiguration.class)
@Transactional
@RecordApplicationEvents
class ProjectInquiryServiceTest {

  @Autowired
  private ProjectInquiryService service;

  @Autowired
  private ProjectInquiryRepository inquiries;

  @Autowired
  private JdbcTemplate jdbc;

  private CreateInquiryRequest request(
    String description,
    String inspirationUrl,
    String productId
  ) {
    return new CreateInquiryRequest(
      "pl",
      "  Anna Kowalska  ",
      "ANNA@EXAMPLE.COM",
      "website",
      description,
      inspirationUrl,
      productId
    );
  }

  @Test
  void shouldSaveInquiryWithNormalizedDetails() {
    long initialCount = inquiries.count();

    var created = service.createInquiry(
      request(
        "  Potrzebuję strony dla swojej pracowni.  ",
        "https://example.com/inspiration",
        null
      )
    );

    var saved = inquiries.findById(created.getId()).orElseThrow();

    assertThat(inquiries.count()).isEqualTo(initialCount + 1);
    assertThat(saved.getCreatedAt()).isNotNull();
    assertThat(saved.getStatus()).isEqualTo("new");
    assertThat(saved.getName()).isEqualTo("Anna Kowalska");
    assertThat(saved.getEmail()).isEqualTo("anna@example.com");
    assertThat(saved.getDescription())
      .isEqualTo("Potrzebuję strony dla swojej pracowni.");
    assertThat(saved.getInspirationUrl())
      .isEqualTo("https://example.com/inspiration");
    assertThat(saved.getProductId()).isNull();
  }

  @Test
  void shouldEnqueueConfirmationWhenInquiryIsCreated(
    ApplicationEvents events
  ) {
    var created = service.createInquiry(
      request(
        "Potrzebuję strony internetowej dla mojej firmy.",
        null,
        null
      )
    );

    var confirmation = jdbc.queryForMap("""
    SELECT status, attempts, sent_at
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, created.getId());

    assertThat(confirmation.get("status")).isEqualTo("PENDING");
    assertThat(confirmation.get("attempts")).isEqualTo(0);
    assertThat(confirmation.get("sent_at")).isNull();
    assertThat(events.stream(InquiryConfirmationRequested.class))
      .containsExactly(new InquiryConfirmationRequested(created.getId()));
  }

  @Test
  void shouldSaveInquiryAndNotifyAdminWhenRecipientLimitIsExceeded(
    ApplicationEvents events
  ) {
    long initialCount = inquiries.count();

    for (int attempt = 0; attempt < 3; attempt++) {
      service.createInquiry(
        request("Example project " + attempt, null, null)
      );
    }

    var fourth = service.createInquiry(
      request("Another project inquiry", null, null)
    );

    assertThat(inquiries.count()).isEqualTo(initialCount + 4);
    assertThat(inquiries.existsById(fourth.getId())).isTrue();

    assertThat(confirmationCount(fourth.getId())).isZero();

    var notifications = jdbc.queryForObject("""
    SELECT COUNT(*)
    FROM admin_notifications
    WHERE resource_id = ?
      AND event_type = 'INQUIRY_CREATED'
      AND channel = 'EMAIL'
    """, Long.class, fourth.getId());

    assertThat(notifications).isEqualTo(1L);

    assertThat(events.stream(InquiryConfirmationRequested.class))
      .hasSize(3);
  }

  @Test
  void shouldRestoreRecipientBudgetAfterTransactionRollback() {
    var email = "rollback-" + UUID.randomUUID() + "@example.com";

    var request = new CreateInquiryRequest(
      "pl",
      "Anna Kowalska",
      email,
      "website",
      "Example project inquiry.",
      null,
      null
    );

    var rolledBack = service.createInquiry(request);

    assertThat(confirmationCount(rolledBack.getId())).isEqualTo(1L);

    TestTransaction.flagForRollback();
    TestTransaction.end();

    TestTransaction.start();

    assertThat(inquiries.existsById(rolledBack.getId())).isFalse();
    assertThat(confirmationCount(rolledBack.getId())).isZero();

    for (int attempt = 0; attempt < 3; attempt++) {
      var created = service.createInquiry(request);

      assertThat(confirmationCount(created.getId())).isEqualTo(1L);
    }

    var fourth = service.createInquiry(request);

    assertThat(confirmationCount(fourth.getId())).isZero();
  }

  @Test
  void shouldAcceptAnActiveProductReference() {
    var created = service.createInquiry(
      new CreateInquiryRequest(
        "pl",
        "Anna Kowalska",
        "anna@example.com",
        "embroideredProduct",
        "Proszę o wycenę personalizacji bluzy.",
        null,
        "  embroidered-002  "
      )
    );

    assertThat(created.getProductId()).isEqualTo("embroidered-002");
  }

  @Test
  void shouldRejectMissingProductWithoutSavingInquiry(
    ApplicationEvents events
  ) {
    long initialCount = inquiries.count();

    assertThatThrownBy(() ->
      service.createInquiry(
        request("Opis projektu.", null, "missing-product")
      )
    )
      .isInstanceOf(InquiryProductUnavailableException.class);

    assertThat(inquiries.count()).isEqualTo(initialCount);
    assertThat(events.stream(InquiryConfirmationRequested.class))
      .isEmpty();
  }

  @Test
  void shouldRejectBlankDescriptionWithoutSavingInquiry() {
    long initialCount = inquiries.count();

    assertThatThrownBy(() ->
      service.createInquiry(request("   ", null, null))
    )
      .isInstanceOf(ConstraintViolationException.class);

    assertThat(inquiries.count()).isEqualTo(initialCount);
  }

  @Test
  void shouldRejectInvalidInspirationUrlsWithoutSavingInquiry() {
    long initialCount = inquiries.count();

    String[] invalidUrls = {
      "ftp://example.com/file",
      "https://",
      "https://user:password@example.com",
      "https://bad host.example"
    };

    for (String url : invalidUrls) {
      assertThatThrownBy(() ->
        service.createInquiry(request("Opis projektu.", url, null))
      )
        .isInstanceOf(ConstraintViolationException.class);
    }

    assertThat(inquiries.count()).isEqualTo(initialCount);
  }

  private Long confirmationCount(UUID inquiryId) {
    return jdbc.queryForObject("""
    SELECT COUNT(*)
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, Long.class, inquiryId);
  }
}
