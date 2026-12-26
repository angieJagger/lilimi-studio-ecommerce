package pl.lilimi.order;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import jakarta.mail.Multipart;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import pl.lilimi.CustomerMessagesTestSupport;
import pl.lilimi.order.application.*;
import pl.lilimi.order.domain.*;
import pl.lilimi.shared.mail.MailSenderProperties;
import pl.lilimi.shop.ShopProperties;

import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PurchaseDocumentTest {

  private final OrderConfirmationMessageFactory messages =
    new OrderConfirmationMessageFactory(
      CustomerMessagesTestSupport.createMessages(),
      new ShopProperties("Lilimi Studio", "contact@example.com", true)
    );

  private final PurchaseDocumentPdf renderer = new PurchaseDocumentPdf();

  @Test
  void polishSnapshotProducesReadablePdfAndMimeAttachment() throws Exception {
    var order = new Order("pl", new OrderContact("Zażółć Gęślą", "preview@example.com", null),
      OrderDelivery.digital(), 2900, 0);
    var id = UUID.fromString("11111111-2222-4333-8444-555555555555");
    ReflectionTestUtils.setField(order, "id", id);
    ReflectionTestUtils.setField(order, "createdAt", Instant.parse("2026-12-01T10:00:00Z"));
    var item = OrderItem.digital(order, 1, "pattern-001", "Leśny smok — wzór haftu", UUID.randomUUID(), 2900);

    var items = List.of(item);
    var paidAt = Instant.parse("2026-12-01T10:01:00Z");
    var sellerDetails = "Lilimi Studio\n[Dane sprzedawcy do uzupełnienia]";
    var paymentMethod = "Karta płatnicza";

    var confirmation = messages.createPurchaseEmail(
      order, items, paidAt, true, sellerDetails, "", paymentMethod, ""
    );

    var data = messages.createPurchaseDocumentData(
      order, items, paidAt, true, sellerDetails, "", paymentMethod
    );

    var pdf = renderer.render(data);
    try (var document = Loader.loadPDF(pdf)) {
      var text = new PDFTextStripper().getText(document);
      assertThat(text).contains(
        "Dowód sprzedaży",
        "TRYB TESTOWY",
        "Zażółć Gęślą",
        "Leśny smok",
        "29,00 PLN",
        "2026-12-01 11:01"
      );
    }
    savePreview("Lilimi-zakup-testowy.pdf", pdf);

    @SuppressWarnings("unchecked")
    var provider = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
    var sender = mock(JavaMailSender.class);
    when(provider.getIfAvailable()).thenReturn(sender);
    var mime = new MimeMessage(Session.getInstance(new Properties()));
    when(sender.createMimeMessage()).thenReturn(mime);
    new PurchaseDocumentMailService(
      provider,
      new MailSenderProperties("sender@example.com")
    ).send(id, confirmation, pdf);
    verify(sender).send(mime);
    var output = new ByteArrayOutputStream();
    mime.writeTo(output);
    var parsed = new MimeMessage(Session.getInstance(new Properties()),
      new ByteArrayInputStream(output.toByteArray()));
    assertThat(parsed.getSubject()).isEqualTo(confirmation.subject());
    assertThat(parsed.getFrom()[0].toString())
      .isEqualTo("sender@example.com");
    assertThat(parsed.getAllRecipients()[0].toString()).isEqualTo("preview@example.com");
    assertThat(findPdf((Multipart) parsed.getContent())).isEqualTo(pdf);
  }

  @Test
  void longTextAndUnsupportedSymbolsCanBeRenderedAcrossPages() throws Exception {
    var order = new Order(
      "pl",
      new OrderContact("Jan Kowalski", "preview@example.com", null),
      OrderDelivery.digital(),
      2900,
      0
    );

    var createdAt = Instant.parse("2026-12-01T10:00:00Z");
    ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
    ReflectionTestUtils.setField(order, "createdAt", createdAt);

    var item = OrderItem.digital(
      order, 1, "pattern-001", "Wzór haftu", UUID.randomUUID(), 2900
    );

    var footer = "Żółty produkt 😀 ".repeat(1200) + "\nKONIEC";

    var data = messages.createPurchaseDocumentData(
      order,
      List.of(item),
      createdAt.plusSeconds(60),
      true,
      "Lilimi Studio",
      footer,
      "Karta płatnicza"
    );

    var pdf = renderer.render(data);

    try (var document = Loader.loadPDF(pdf)) {
      assertThat(document.getNumberOfPages()).isGreaterThan(1);

      var text = new PDFTextStripper().getText(document);
      assertThat(text).contains("Żółty produkt", "KONIEC");
    }
  }


  @Test
  void mixedOrderIncludesGarmentOptionsGenericVariantsAndDelivery() throws Exception {
    var order = new Order("en", new OrderContact("Test Customer", "preview@example.com", null),
      OrderDelivery.courier("inpost-courier", "Testowa 12", null, "00-001", "Warszawa", "PL"),
      66700, 1200);
    ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
    var date = Instant.parse("2026-12-01T10:00:00Z");
    ReflectionTestUtils.setField(order, "createdAt", date);
    var garment = OrderItem.sweatshirt(order, 1, "sweatshirt-001", "Embroidered hoodie",
      "pattern-001", "Forest dragon", "women", "M", "black", "small-front", 2, 29900);
    var physical = OrderItem.physical(order, 2, "physical-001", "Mug", Map.of("Capacity", "300 ml"), 1, 4000);
    var digital = OrderItem.digital(order, 3, "pattern-001", "Forest dragon ZIP", UUID.randomUUID(), 2900);

    var items = List.of(garment, physical, digital);
    var paidAt = date.plusSeconds(60);
    var sellerDetails = "Lilimi Studio";
    var footer = "Contact us by email.";
    var paymentMethod = "Card";

    var message = messages.createPurchaseEmail(
      order, items, paidAt, true, sellerDetails, footer, paymentMethod, ""
    );

    assertThat(message.text()).contains(
      "Quantity: 2",
      "Size: M",
      "Colour: Black",
      "Embroidery: Small front embroidery",
      "Variant: Capacity: 300 ml",
      "Total: 679.00 PLN",
      "Delivery: 12.00 PLN",
      "Address: Testowa 12",
      "Courier: InPost"
    );

    var data = messages.createPurchaseDocumentData(
      order, items, paidAt, true, sellerDetails, footer, paymentMethod
    );

    var pdf = renderer.render(data);

    try (var document = Loader.loadPDF(pdf)) {
      var text = new PDFTextStripper().getText(document);

      assertThat(text).contains(
        "Proof of purchase",
        "Embroidered hoodie",
        "Size: M",
        "Colour: Black",
        "Mug",
        "Variant: Capacity: 300 ml",
        "Forest dragon ZIP",
        "679.00 PLN",
        "12.00 PLN",
        "Address: Testowa 12",
        "Courier: InPost",
        "Payment method: Card",
        "Contact us by email."
      );
    }
    savePreview("Lilimi-zakup-mieszany-testowy.pdf", pdf);
  }

  private static void savePreview(String fileName, byte[] pdf) throws IOException {
    var previewDir = System.getProperty("purchase.preview.dir");

    if (previewDir == null || previewDir.isBlank()) {
      return;
    }

    var directory = Files.createDirectories(Path.of(previewDir));
    Files.write(directory.resolve(fileName), pdf);
  }

  private static byte[] findPdf(Multipart multipart) throws Exception {
    for (int i = 0; i < multipart.getCount(); i++) {
      var part = multipart.getBodyPart(i);
      if (part.isMimeType("application/pdf")) {
        assertThat(part.getFileName()).endsWith(".pdf");
        return part.getInputStream().readAllBytes();
      }
      if (part.getContent() instanceof Multipart nested) {
        var found = findPdf(nested);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }
}
