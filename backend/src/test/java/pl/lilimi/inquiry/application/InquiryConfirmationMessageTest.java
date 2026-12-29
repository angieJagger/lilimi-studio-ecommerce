package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class InquiryConfirmationMessageTest {

  private static final String RECIPIENT = "customer@example.com";
  private static final String SUBJECT = "Inquiry confirmation";
  private static final String TEXT = "Your inquiry has been received.";

  @ParameterizedTest
  @CsvSource({
    ", Subject, Text",
    "customer@example.com, , Text",
    "customer@example.com, Subject, "
  })
  void shouldRejectNullFields(
    String recipient,
    String subject,
    String text
  ) {
    assertThatNullPointerException()
      .isThrownBy(() ->
        new InquiryConfirmationMessage(recipient, subject, text)
      );
  }

  @ParameterizedTest
  @CsvSource({
    "'   ', Subject, Text",
    "customer@example.com, '   ', Text",
    "customer@example.com, Subject, '   '"
  })
  void shouldRejectBlankFields(
    String recipient,
    String subject,
    String text
  ) {
    assertThatIllegalArgumentException()
      .isThrownBy(() ->
        new InquiryConfirmationMessage(recipient, subject, text)
      );
  }

  @ParameterizedTest
  @ValueSource(strings = {"\r", "\n", "\r\n"})
  void shouldRejectLineBreaksInRecipient(String lineBreak) {
    assertThatIllegalArgumentException()
      .isThrownBy(() ->
        new InquiryConfirmationMessage(
          RECIPIENT + lineBreak + "invalid",
          SUBJECT,
          TEXT
        )
      );
  }

  @ParameterizedTest
  @ValueSource(strings = {"\r", "\n", "\r\n"})
  void shouldRejectLineBreaksInSubject(String lineBreak) {
    assertThatIllegalArgumentException()
      .isThrownBy(() ->
        new InquiryConfirmationMessage(
          RECIPIENT,
          SUBJECT + lineBreak + "invalid",
          TEXT
        )
      );
  }

  @Test
  void shouldAllowMultilineMessageBody() {
    var text = "First paragraph.\n\nSecond paragraph.";

    var message = new InquiryConfirmationMessage(
      RECIPIENT,
      SUBJECT,
      text
    );

    assertThat(message.text()).isEqualTo(text);
  }

  @Test
  void shouldRedactSensitiveDataInToString() {
    var message = new InquiryConfirmationMessage(
      RECIPIENT,
      SUBJECT,
      TEXT
    );

    assertThat(message.toString())
      .contains("[REDACTED]")
      .doesNotContain(RECIPIENT, SUBJECT, TEXT);
  }
}
