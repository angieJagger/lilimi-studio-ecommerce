package pl.lilimi.inquiry.application;

import org.springframework.stereotype.Component;

import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.shared.i18n.CustomerMessages;
import pl.lilimi.shop.ShopProperties;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

@Component
public class InquiryConfirmationMessageFactory {

  private static final DateTimeFormatter SUBMISSION_DATE_FORMAT =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
      .withZone(ZoneOffset.UTC);

  private final CustomerMessages messages;
  private final ShopProperties shop;

  public InquiryConfirmationMessageFactory(
    CustomerMessages messages,
    ShopProperties shop
  ) {
    this.messages = messages;
    this.shop = shop;
  }

  public InquiryConfirmationMessage create(ProjectInquiry inquiry) {
    Objects.requireNonNull(inquiry, "Inquiry is required");
    Objects.requireNonNull(inquiry.getId(), "Saved inquiry is required");
    Objects.requireNonNull(inquiry.getCreatedAt(), "Submission date is required");

    var language = inquiry.getLanguage();

    var projectType = messages.text(
      language,
      "mail.inquiry.type." + inquiry.getProjectType()
    );

    var subject = messages.text(
      language,
      "mail.inquiry.subject",
      shop.name()
    );

    var text = messages.text(
      language,
      "mail.inquiry.body",
      shop.name(),
      inquiry.getId().toString(),
      projectType,
      SUBMISSION_DATE_FORMAT.format(inquiry.getCreatedAt()),
      shop.contactEmail()
    );

    return new InquiryConfirmationMessage(
      inquiry.getEmail(),
      subject,
      text
    );
  }
}
