package pl.lilimi.order.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import pl.lilimi.order.domain.Order;
import pl.lilimi.shared.i18n.CustomerMessages;

import java.net.URI;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

@Component
public class DigitalDownloadEmailMessageFactory {

  private static final DateTimeFormatter EXPIRY_FORMAT =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
      .withZone(ZoneOffset.UTC);

  private final String publicBaseUrl;
  private final CustomerMessages messages;
  private final String shopName;
  private final String contactEmail;

  public DigitalDownloadEmailMessageFactory(
    @Value("${lilimi.public-base-url:https://lilimistudio.com}")
    String publicBaseUrl,
    CustomerMessages messages,
    @Value("${lilimi.shop.name:Lilimi Studio}")
    String shopName,
    @Value("${lilimi.shop.contact-email:contact@lilimistudio.com}")
    String contactEmail
  ) {
    this.publicBaseUrl = validateBaseUrl(publicBaseUrl);
    this.messages = messages;
    this.shopName = shopName;
    this.contactEmail = contactEmail;
  }

  public DigitalDownloadEmailMessage create(
    Order order,
    IssuedDigitalDownloadToken issued
  ) {
    String section = createDownloadSection(order, issued);
    String language = order.getLanguage();

    String subject = messages.text(
      language,
      "mail.downloads.subject",
      shopName
    );

    String text = messages.text(
      language,
      "mail.downloads.paymentConfirmed",
      order.getId().toString()
    ) + "\n\n"
      + section
      + "\n\n"
      + messages.text(language, "mail.contact", contactEmail)
      + "\n\n"
      + shopName
      + "\n";

    return new DigitalDownloadEmailMessage(
      order.getContact().getEmail(),
      subject,
      text
    );
  }

  public String createDownloadSection(
    Order order,
    IssuedDigitalDownloadToken issued
  ) {
    Objects.requireNonNull(order);
    Objects.requireNonNull(issued);

    if (!issued.orderId().equals(order.getId())) {
      throw new IllegalArgumentException(
        "Download token belongs to another order"
      );
    }

    if (issued.rawToken() == null
      || !issued.rawToken().matches("[A-Za-z0-9_-]{43}")) {
      throw new IllegalArgumentException(
        "Invalid digital download token"
      );
    }

    String language = "pl".equals(order.getLanguage())
      ? "pl"
      : "en";

    String link = publicBaseUrl
      + "/" + language
      + "/downloads#token="
      + issued.rawToken();

    String expiresAt = EXPIRY_FORMAT.format(issued.expiresAt());

    return String.join(
      "\n\n",
      messages.text(language, "mail.downloads.heading"),
      messages.text(language, "mail.downloads.intro")
        + "\n" + link,
      messages.text(language, "mail.downloads.expiry", expiresAt)
        + "\n"
        + messages.text(language, "mail.downloads.reusable"),
      messages.text(language, "mail.downloads.private"),
      messages.text(language, "mail.downloads.account")
    );
  }

  private static String validateBaseUrl(String value) {
    Objects.requireNonNull(value);

    URI uri = URI.create(value);

    boolean localHttp = "http".equalsIgnoreCase(uri.getScheme())
      && (
      "localhost".equalsIgnoreCase(uri.getHost())
        || "127.0.0.1".equals(uri.getHost())
    );

    if (
      uri.getHost() == null
        || !(
        "https".equalsIgnoreCase(uri.getScheme())
          || localHttp
      )
        || uri.getRawUserInfo() != null
        || uri.getRawQuery() != null
        || uri.getRawFragment() != null
        || !(
        uri.getPath().isEmpty()
          || "/".equals(uri.getPath())
      )
    ) {
      throw new IllegalArgumentException(
        "Invalid public base URL"
      );
    }

    return value.replaceAll("/+$", "");
  }
}
