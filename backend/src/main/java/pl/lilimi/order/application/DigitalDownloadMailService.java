package pl.lilimi.order.application;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import pl.lilimi.shared.mail.MailSenderProperties;

import java.util.Objects;

@Service
public class DigitalDownloadMailService {

  private final ObjectProvider<JavaMailSender> mailSender;
  private final MailSenderProperties mailProperties;

  public DigitalDownloadMailService(
    ObjectProvider<JavaMailSender> mailSender,
    MailSenderProperties mailProperties
  ) {
    this.mailSender = mailSender;
    this.mailProperties = mailProperties;
  }

  public void send(DigitalDownloadEmailMessage downloadMessage) {
    Objects.requireNonNull(downloadMessage);

    var sender = mailSender.getIfAvailable();

    if (sender == null) {
      throw new IllegalStateException(
        "DIGITAL_DOWNLOAD_SMTP_UNAVAILABLE"
      );
    }

    var message = new SimpleMailMessage();
    message.setFrom(mailProperties.from());
    message.setTo(downloadMessage.recipient());
    message.setSubject(downloadMessage.subject());
    message.setText(downloadMessage.text());

    sender.send(message);
  }
}
