package pl.lilimi.order.application;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import pl.lilimi.shared.mail.MailSenderProperties;

@Service
public class OrderConfirmationMailService {

  private final ObjectProvider<JavaMailSender> mailSender;
  private final MailSenderProperties mailProperties;

  public OrderConfirmationMailService(
    ObjectProvider<JavaMailSender> mailSender,
    MailSenderProperties mailProperties
  ) {
    this.mailSender = mailSender;
    this.mailProperties = mailProperties;
  }

  public void send(OrderConfirmationMessage confirmation) {
    var sender = mailSender.getIfAvailable();

    if (sender == null) {
      throw new IllegalStateException(
        "ORDER_CONFIRMATION_SMTP_UNAVAILABLE"
      );
    }

    var message = new SimpleMailMessage();
    message.setFrom(mailProperties.from());
    message.setTo(confirmation.recipient());
    message.setSubject(confirmation.subject());
    message.setText(confirmation.text());

    sender.send(message);
  }
}
