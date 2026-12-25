package pl.lilimi.inquiry.application;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import pl.lilimi.shared.mail.MailSenderProperties;
import pl.lilimi.shop.ShopProperties;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Service
public class InquiryConfirmationMailService {

  private final ObjectProvider<JavaMailSender> mailSender;
  private final MailSenderProperties mailProperties;
  private final ShopProperties shop;

  public InquiryConfirmationMailService(
    ObjectProvider<JavaMailSender> mailSender,
    MailSenderProperties mailProperties,
    ShopProperties shop
  ) {
    this.mailSender = mailSender;
    this.mailProperties = mailProperties;
    this.shop = shop;
  }

  public void send(InquiryConfirmationMessage confirmation) {
    Objects.requireNonNull(confirmation, "Confirmation is required");

    var sender = mailSender.getIfAvailable();

    if (sender == null) {
      throw new InquiryMailSenderUnavailableException();
    }

    sender.send(message -> {
      var helper = new MimeMessageHelper(
        message,
        StandardCharsets.UTF_8.name()
      );

      helper.setFrom(mailProperties.from(), shop.name());
      helper.setReplyTo(shop.contactEmail());
      helper.setTo(confirmation.recipient());
      helper.setSubject(confirmation.subject());
      helper.setText(confirmation.text(), false);
    });
  }
}
