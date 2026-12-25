package pl.lilimi.inquiry.application;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;

import pl.lilimi.shared.mail.MailSenderProperties;
import pl.lilimi.shop.ShopProperties;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InquiryConfirmationMailServiceTest {

  @Mock
  private ObjectProvider<JavaMailSender> mailSender;

  @Mock
  private JavaMailSender sender;

  private InquiryConfirmationMailService service;

  @BeforeEach
  void setUp() {
    service = new InquiryConfirmationMailService(
      mailSender,
      new MailSenderProperties("sender@example.com"),
      new ShopProperties(
        "Pracownia Łucji",
        "contact@example.com",
        true
      )
    );
  }

  @Test
  void shouldSendMessageWithConfiguredSenderAndReplyTo()
    throws Exception {

    when(mailSender.getIfAvailable()).thenReturn(sender);

    var confirmation = createConfirmation();

    service.send(confirmation);

    var captor = ArgumentCaptor.forClass(
      MimeMessagePreparator.class
    );

    verify(sender).send(captor.capture());

    var session = Session.getInstance(new Properties());
    var message = new MimeMessage(session);

    captor.getValue().prepare(message);

    var output = new ByteArrayOutputStream();
    message.writeTo(output);

    var parsed = new MimeMessage(
      session,
      new ByteArrayInputStream(output.toByteArray())
    );

    var from = (InternetAddress) parsed.getFrom()[0];
    var replyTo = (InternetAddress) parsed.getReplyTo()[0];
    var recipient = (InternetAddress) parsed.getAllRecipients()[0];

    assertThat(from.getAddress())
      .isEqualTo("sender@example.com");

    assertThat(from.getPersonal())
      .isEqualTo("Pracownia Łucji");

    assertThat(replyTo.getAddress())
      .isEqualTo("contact@example.com");

    assertThat(recipient.getAddress())
      .isEqualTo(confirmation.recipient());

    assertThat(parsed.getSubject())
      .isEqualTo(confirmation.subject());

    assertThat(parsed.getContent())
      .isEqualTo(confirmation.text());

    assertThat(parsed.isMimeType("text/plain")).isTrue();

    assertThat(parsed.getContentType())
      .containsIgnoringCase("UTF-8");
  }

  @Test
  void shouldReportMissingSmtpConfiguration() {
    when(mailSender.getIfAvailable()).thenReturn(null);

    assertThatThrownBy(() -> service.send(createConfirmation()))
      .isInstanceOf(InquiryMailSenderUnavailableException.class)
      .hasMessage("INQUIRY_CONFIRMATION_SMTP_UNAVAILABLE");
  }

  @Test
  void shouldPropagateSmtpFailure() {
    when(mailSender.getIfAvailable()).thenReturn(sender);

    doThrow(new MailSendException("SMTP unavailable"))
      .when(sender).send(any(MimeMessagePreparator.class));

    assertThatThrownBy(() -> service.send(createConfirmation()))
      .isInstanceOf(MailSendException.class);
  }

  private InquiryConfirmationMessage createConfirmation() {
    return new InquiryConfirmationMessage(
      "customer@example.com",
      "Potwierdzenie otrzymania zapytania",
      "Dziękuję za przesłanie zapytania dotyczącego haftu."
    );
  }
}
