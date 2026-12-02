package pl.lilimi.order.application;

import jakarta.mail.MessagingException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class PurchaseDocumentMailService {
  private final ObjectProvider<JavaMailSender> senderProvider;
  private final String from;

  public PurchaseDocumentMailService(ObjectProvider<JavaMailSender> senderProvider,
    @Value("${lilimi.mail.from:contact@lilimistudio.com}") String from) {
    this.senderProvider = senderProvider;
    this.from = from;
  }

  public void send(UUID orderId, OrderConfirmationMessage confirmation, byte[] pdf) {
    var sender = senderProvider.getIfAvailable();
    if (sender == null) {
      throw new IllegalStateException("PURCHASE_DOCUMENT_SMTP_UNAVAILABLE");
    }
    try {
      var message = sender.createMimeMessage();
      var helper = new MimeMessageHelper(message, true, "UTF-8");
      helper.setFrom(from);
      helper.setTo(confirmation.recipient());
      helper.setSubject(confirmation.subject());
      helper.setText(confirmation.text(), false);
      helper.addAttachment("purchase-" + orderId + ".pdf", new ByteArrayResource(pdf), "application/pdf");
      sender.send(message);
    } catch (MessagingException exception) {
      throw new IllegalStateException("Could not create purchase email", exception);
    }
  }
}
