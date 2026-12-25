package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.NoSuchMessageException;
import org.springframework.mail.MailSendException;

import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository.Claim;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InquiryConfirmationEmailProcessorTest {

  private static final Instant NOW =
    Instant.parse("2026-12-21T10:00:00Z");

  private static final Clock CLOCK =
    Clock.fixed(NOW, ZoneOffset.UTC);

  private final UUID inquiryId = UUID.randomUUID();

  private final Claim claim =
    new Claim(inquiryId, UUID.randomUUID(), 1);

  private final InquiryConfirmationMessage message =
    new InquiryConfirmationMessage(
      "anna@example.com",
      "Inquiry confirmation",
      "Your inquiry has been received."
    );

  @Mock
  private InquiryConfirmationEmailRepository queue;

  @Mock
  private ProjectInquiryRepository inquiries;

  @Mock
  private InquiryConfirmationMessageFactory messageFactory;

  @Mock
  private InquiryConfirmationMailService mailService;

  @Mock
  private ProjectInquiry inquiry;

  private InquiryConfirmationEmailProcessor processor;

  @BeforeEach
  void setUp() {
    processor = new InquiryConfirmationEmailProcessor(
      queue,
      inquiries,
      messageFactory,
      mailService,
      CLOCK
    );
  }

  @Test
  void shouldSendAndCompleteConfirmation() {
    prepareDelivery();

    when(queue.complete(claim, NOW)).thenReturn(true);

    processor.process(inquiryId);

    var order = inOrder(queue, inquiries, messageFactory, mailService);

    order.verify(queue).claim(inquiryId, NOW);
    order.verify(inquiries).findById(inquiryId);
    order.verify(messageFactory).create(inquiry);
    order.verify(mailService).send(message);
    order.verify(queue).complete(claim, NOW);

    verify(queue, never()).recordFailure(any(), any(), any());
  }

  @Test
  void shouldSkipDeliveryWhenClaimIsUnavailable() {
    when(queue.claim(inquiryId, NOW)).thenReturn(Optional.empty());

    processor.process(inquiryId);

    verifyNoInteractions(inquiries, messageFactory, mailService);
    verify(queue, never()).complete(any(), any());
    verify(queue, never()).recordFailure(any(), any(), any());
  }

  @Test
  void shouldSkipDeliveryWhenInquiryNoLongerExists() {
    when(queue.claim(inquiryId, NOW)).thenReturn(Optional.of(claim));
    when(inquiries.findById(inquiryId)).thenReturn(Optional.empty());

    processor.process(inquiryId);

    verifyNoInteractions(messageFactory, mailService);
    verify(queue, never()).complete(any(), any());
  }

  @Test
  void shouldRecordMailDeliveryFailure() {
    prepareDelivery();

    doThrow(new MailSendException("SMTP delivery failed"))
      .when(mailService).send(message);

    when(queue.recordFailure(claim, NOW, "MAIL_SEND_FAILED"))
      .thenReturn(true);

    processor.process(inquiryId);

    verify(queue).recordFailure(claim, NOW, "MAIL_SEND_FAILED");
    verify(queue, never()).complete(any(), any());
  }

  @Test
  void shouldRecordUnavailableMailSender() {
    prepareDelivery();

    doThrow(new InquiryMailSenderUnavailableException())
      .when(mailService).send(message);

    when(queue.recordFailure(claim, NOW, "SMTP_UNAVAILABLE"))
      .thenReturn(true);

    processor.process(inquiryId);

    verify(queue).recordFailure(claim, NOW, "SMTP_UNAVAILABLE");
    verify(queue, never()).complete(any(), any());
  }

  @Test
  void shouldNotClassifyUnexpectedStateAsUnavailableMailSender() {
    prepareDelivery();

    doThrow(new IllegalStateException("Unexpected state"))
      .when(mailService).send(message);

    assertThatThrownBy(() -> processor.process(inquiryId))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Unexpected state");

    verify(queue, never()).recordFailure(any(), any(), any());
    verify(queue, never()).complete(any(), any());
  }

  @Test
  void shouldNotTreatCompletionFailureAsMailFailure() {
    prepareDelivery();

    when(queue.complete(claim, NOW))
      .thenThrow(new IllegalStateException("Database unavailable"));

    assertThatThrownBy(() -> processor.process(inquiryId))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Database unavailable");

    verify(mailService).send(message);
    verify(queue, never()).recordFailure(any(), any(), any());
  }

  @Test
  void shouldRecordMissingTranslationWithoutSendingEmail() {
    prepareInquiry();

    when(messageFactory.create(inquiry))
      .thenThrow(new NoSuchMessageException("mail.inquiry.subject"));

    when(queue.recordFailure(claim, NOW, "MESSAGE_TRANSLATION_MISSING"))
      .thenReturn(true);

    processor.process(inquiryId);

    verify(queue).recordFailure(claim, NOW, "MESSAGE_TRANSLATION_MISSING");
    verify(queue, never()).complete(any(), any());
    verifyNoInteractions(mailService);
  }

  @Test
  void shouldRecordMessagePreparationFailureWithoutSendingEmail() {
    prepareInquiry();

    when(messageFactory.create(inquiry))
      .thenThrow(new IllegalArgumentException("Invalid message content"));

    when(queue.recordFailure(claim, NOW, "MESSAGE_PREPARATION_FAILED"))
      .thenReturn(true);

    processor.process(inquiryId);

    verify(queue).recordFailure(claim, NOW, "MESSAGE_PREPARATION_FAILED");
    verify(queue, never()).complete(any(), any());
    verifyNoInteractions(mailService);
  }

  private void prepareInquiry() {
    when(queue.claim(inquiryId, NOW)).thenReturn(Optional.of(claim));
    when(inquiries.findById(inquiryId)).thenReturn(Optional.of(inquiry));
  }

  private void prepareDelivery() {
    prepareInquiry();
    when(messageFactory.create(inquiry)).thenReturn(message);
  }
}
