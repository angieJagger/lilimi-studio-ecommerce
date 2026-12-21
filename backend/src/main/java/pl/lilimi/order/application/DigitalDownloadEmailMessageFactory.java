package pl.lilimi.order.application;

import org.springframework.stereotype.Component;

import pl.lilimi.order.domain.Order;
import pl.lilimi.shared.i18n.CustomerMessages;
import pl.lilimi.shop.PublicSiteProperties;
import pl.lilimi.shop.ShopProperties;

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
  private final ShopProperties shopProperties;

  public DigitalDownloadEmailMessageFactory(
    PublicSiteProperties site,
    CustomerMessages messages,
    ShopProperties shopProperties
  ) {
    this.publicBaseUrl = site.publicBaseUrl();
    this.messages = messages;
    this.shopProperties = shopProperties;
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
      shopProperties.name()
    );

    String text = messages.text(
      language,
      "mail.downloads.paymentConfirmed",
      order.getId().toString()
    ) + "\n\n"
      + section
      + "\n\n"
      + messages.text(language, "mail.contact", shopProperties.contactEmail())
      + "\n\n"
      + shopProperties.name()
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
}
