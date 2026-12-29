package pl.lilimi.inquiry.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.NoSuchMessageException;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository.Claim;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

@Component
public class InquiryConfirmationEmailProcessor {

  private static final Logger log =
    LoggerFactory.getLogger(InquiryConfirmationEmailProcessor.class);

  private final InquiryConfirmationEmailRepository queue;
  private final ProjectInquiryRepository inquiries;
  private final InquiryConfirmationMessageFactory messageFactory;
  private final InquiryConfirmationMailService mailService;
  private final Clock clock;

  public InquiryConfirmationEmailProcessor(
    InquiryConfirmationEmailRepository queue,
    ProjectInquiryRepository inquiries,
    InquiryConfirmationMessageFactory messageFactory,
    InquiryConfirmationMailService mailService,
    Clock clock
  ) {
    this.queue = queue;
    this.inquiries = inquiries;
    this.messageFactory = messageFactory;
    this.mailService = mailService;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void process(UUID inquiryId) {
    Objects.requireNonNull(inquiryId, "Inquiry ID is required");

    queue.claim(inquiryId, clock.instant())
      .ifPresent(this::deliver);
  }

  private void deliver(Claim claim) {
    var inquiry = inquiries.findById(claim.inquiryId());

    if (inquiry.isEmpty()) {
      return;
    }

    InquiryConfirmationMessage message;

    try {
      message = messageFactory.create(inquiry.get());
    } catch (NoSuchMessageException _) {
      handleFailure(claim, "MESSAGE_TRANSLATION_MISSING");
      return;
    } catch (IllegalArgumentException _) {
      handleFailure(claim, "MESSAGE_PREPARATION_FAILED");
      return;
    }

    try {
      mailService.send(message);
    } catch (InquiryMailSenderUnavailableException _) {
      handleFailure(claim, "SMTP_UNAVAILABLE");
      return;
    } catch (MailException _) {
      handleFailure(claim, "MAIL_SEND_FAILED");
      return;
    }

    if (!queue.complete(claim, clock.instant())) {
      log.warn(
        "Inquiry confirmation completion rejected for inquiry {}",
        claim.inquiryId()
      );
    }
  }

  private void handleFailure(Claim claim, String errorCode) {
    if (!queue.recordFailure(claim, clock.instant(), errorCode)) {
      log.warn(
        "Inquiry confirmation failure rejected for inquiry {}",
        claim.inquiryId()
      );
      return;
    }

    log.warn(
      "Inquiry confirmation delivery failed for inquiry {}, attempt {}, code {}",
      claim.inquiryId(),
      claim.attempts(),
      errorCode
    );
  }
}
