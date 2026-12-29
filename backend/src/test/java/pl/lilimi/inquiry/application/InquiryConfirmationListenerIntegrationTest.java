package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.inquiry.api.CreateInquiryRequest;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;
import pl.lilimi.PostgresTestConfiguration;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = {
  "lilimi.mail.inquiry-confirmation.enabled=true"
})
@Import(PostgresTestConfiguration.class)
@Transactional
class InquiryConfirmationListenerIntegrationTest {

  @Autowired
  private ApplicationEventPublisher eventPublisher;

  @Autowired
  private ProjectInquirySubmissionService submissionService;

  @Autowired
  private ProjectInquiryRepository inquiries;

  @Autowired
  private JdbcTemplate jdbc;

  @MockitoBean
  private InquiryConfirmationMailService mailService;

  @MockitoBean(
    name = "inquiryConfirmationScheduler",
    enforceOverride = true
  )
  private ThreadPoolTaskScheduler scheduler;

  @Test
  void shouldNotScheduleConfirmationBeforeCommit() {
    publishConfirmationRequested();

    verify(scheduler, never())
      .schedule(any(Runnable.class), any(Instant.class));
  }

  @Test
  void shouldScheduleConfirmationAfterCommit() {
    publishConfirmationRequested();

    TestTransaction.flagForCommit();
    TestTransaction.end();

    verify(scheduler)
      .schedule(any(Runnable.class), any(Instant.class));
  }

  @Test
  void shouldNotScheduleConfirmationAfterRollback() {
    publishConfirmationRequested();

    TestTransaction.flagForRollback();
    TestTransaction.end();

    verify(scheduler, never())
      .schedule(any(Runnable.class), any(Instant.class));
  }

  @Test
  void shouldDeliverConfirmationAfterInquirySubmissionIsCommitted() {
    var request = new CreateInquiryRequest(
      "pl",
      "Anna Kowalska",
      "anna@example.com",
      "website",
      "Potrzebuję strony internetowej dla swojej firmy.",
      null,
      null
    );

    var inquiry = submissionService.submit(request, List.of());
    var inquiryId = inquiry.getId();

    verifyNoInteractions(mailService);

    TestTransaction.flagForCommit();
    TestTransaction.end();

    try {
      var task = ArgumentCaptor.forClass(Runnable.class);

      verify(scheduler).schedule(task.capture(), any(Instant.class));

      task.getValue().run();

      var message = ArgumentCaptor.forClass(
        InquiryConfirmationMessage.class
      );

      verify(mailService).send(message.capture());

      assertThat(message.getValue().recipient())
        .isEqualTo("anna@example.com");

      assertThat(message.getValue().subject())
        .contains("potwierdzenie otrzymania zapytania");

      assertThat(message.getValue().text())
        .contains(inquiryId.toString());

      var entry = jdbc.queryForMap("""
      SELECT status, attempts, sent_at, claim_token, lease_until
      FROM inquiry_confirmation_emails
      WHERE inquiry_id = ?
      """, inquiryId);

      assertThat(entry.get("status")).isEqualTo("SENT");
      assertThat(entry.get("attempts")).isEqualTo(1);
      assertThat(entry.get("sent_at")).isNotNull();
      assertThat(entry.get("claim_token")).isNull();
      assertThat(entry.get("lease_until")).isNull();
    } finally {
      inquiries.deleteById(inquiryId);
    }
  }

  private void publishConfirmationRequested() {
    eventPublisher.publishEvent(
      new InquiryConfirmationRequested(UUID.randomUUID())
    );
  }
}
