package pl.lilimi.inquiry.application;

import java.util.Objects;

public record InquiryConfirmationMessage(
  String recipient,
  String subject,
  String text
) {

  public InquiryConfirmationMessage {
    Objects.requireNonNull(recipient);
    Objects.requireNonNull(subject);
    Objects.requireNonNull(text);

    if (recipient.isBlank() || subject.isBlank() || text.isBlank()) {
      throw new IllegalArgumentException(
        "Inquiry confirmation fields must not be blank"
      );
    }

    if (containsLineBreak(recipient) || containsLineBreak(subject)) {
      throw new IllegalArgumentException(
        "Email headers must not contain line breaks"
      );
    }
  }

  private static boolean containsLineBreak(String value) {
    return value.contains("\r") || value.contains("\n");
  }

  @Override
  public String toString() {
    return "InquiryConfirmationMessage[content=[REDACTED]]";
  }
}
