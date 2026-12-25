package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pl.lilimi.CustomerMessagesTestSupport;
import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.shop.ShopProperties;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InquiryConfirmationMessageFactoryTest {

  private static final Instant CREATED_AT =
    Instant.parse("2026-12-21T12:30:00Z");

  private final InquiryConfirmationMessageFactory factory =
    new InquiryConfirmationMessageFactory(
      CustomerMessagesTestSupport.createMessages(),
      new ShopProperties(
        "Test Studio",
        "contact@example.com",
        true
      )
    );

  @Test
  void shouldCreatePolishConfirmation() {
    var inquiry = savedInquiry("pl", "website");

    var message = factory.create(inquiry);

    assertThat(message.recipient())
      .isEqualTo("customer@example.com");

    assertThat(message.subject())
      .isEqualTo("Test Studio — potwierdzenie otrzymania zapytania");

    assertThat(message.text())
      .contains("Dziękuję za przesłanie zapytania do Test Studio!")
      .contains("Numer zapytania: " + inquiry.getId())
      .contains("Rodzaj projektu: Web development")
      .contains("Data zgłoszenia: 2026-12-21 12:30 UTC")
      .contains("contact@example.com")
      .doesNotContain("Lilimi Studio");
  }

  @Test
  void shouldCreateEnglishConfirmation() {
    var inquiry = savedInquiry("en", "website");

    var message = factory.create(inquiry);

    assertThat(message.recipient())
      .isEqualTo("customer@example.com");

    assertThat(message.subject())
      .isEqualTo("Test Studio — we have received your inquiry");

    assertThat(message.text())
      .contains("Thank you for contacting Test Studio!")
      .contains("Inquiry reference: " + inquiry.getId())
      .contains("Project type: Web development")
      .contains("Submission date: 2026-12-21 12:30 UTC")
      .contains("contact@example.com")
      .doesNotContain("Lilimi Studio");
  }

  @ParameterizedTest
  @CsvSource({
    "embroideredProduct, Produkt haftowany, Embroidered product",
    "uxUi, UX/UI i Figma, UX/UI and Figma",
    "website, Web development, Web development",
    "wordpress, WordPress i WooCommerce, WordPress and WooCommerce",
    "graphicDesign, Grafika, Graphic design",
    "digitizing, Digitalizacja haftu, Embroidery digitizing",
    "other, Inny pomysł, Other idea"
  })
  void shouldTranslateProjectType(
    String projectType,
    String polishLabel,
    String englishLabel
  ) {
    var polish = factory.create(savedInquiry("pl", projectType));
    var english = factory.create(savedInquiry("en", projectType));

    assertThat(polish.text())
      .contains("Rodzaj projektu: " + polishLabel);

    assertThat(english.text())
      .contains("Project type: " + englishLabel);
  }

  @Test
  void shouldNotIncludeCustomerSuppliedContent() {
    var inquiry = savedInquiry("pl", "website");

    var message = factory.create(inquiry);

    assertThat(message.text())
      .doesNotContain(inquiry.getDescription())
      .doesNotContain(inquiry.getInspirationUrl())
      .doesNotContain(inquiry.getEmail())
      .doesNotContain(inquiry.getName());
  }

  private ProjectInquiry savedInquiry(
    String language,
    String projectType
  ) {
    var inquiry = new ProjectInquiry(
      language,
      "Anna Kowalska",
      "customer@example.com",
      projectType,
      "Private customer description",
      "https://example.com/inspiration",
      null
    );

    ReflectionTestUtils.setField(
      inquiry, "id", UUID.randomUUID()
    );

    ReflectionTestUtils.setField(
      inquiry, "createdAt", CREATED_AT
    );

    return inquiry;
  }
}
