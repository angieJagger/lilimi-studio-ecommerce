package pl.lilimi.inquiry;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.inquiry.api.CreateInquiryRequest;
import pl.lilimi.inquiry.application.InquiryConfirmationRequested;
import pl.lilimi.inquiry.application.InquiryConfirmationRateLimiter;
import pl.lilimi.inquiry.application.ProjectInquiryService;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = {
  "lilimi.mail.inquiry-confirmation.enabled=false"
})
@Import(PostgresTestConfiguration.class)
@Transactional
@RecordApplicationEvents
class InquiryConfirmationDisabledIntegrationTest {

  @Autowired
  private ProjectInquiryService service;

  @Autowired
  private ProjectInquiryRepository inquiries;

  @Autowired
  private JdbcTemplate jdbc;

  @MockitoBean
  private InquiryConfirmationRateLimiter confirmationRateLimiter;

  @Test
  void shouldSaveInquiryWithoutEnqueuingConfirmation(
    ApplicationEvents events
  ) {
    var created = service.createInquiry(
      new CreateInquiryRequest(
        "pl",
        "Anna Kowalska",
        "anna@example.com",
        "website",
        "Potrzebuję strony internetowej dla swojej firmy.",
        null,
        null
      )
    );

    assertThat(inquiries.existsById(created.getId())).isTrue();

    assertThat(jdbc.queryForObject("""
      SELECT COUNT(*)
      FROM inquiry_confirmation_emails
      WHERE inquiry_id = ?
      """, Long.class, created.getId()))
      .isZero();

    assertThat(events.stream(InquiryConfirmationRequested.class))
      .isEmpty();

    verifyNoInteractions(confirmationRateLimiter);
  }
}
