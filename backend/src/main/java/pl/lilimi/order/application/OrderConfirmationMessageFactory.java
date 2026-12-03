package pl.lilimi.order.application;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import pl.lilimi.shared.i18n.CustomerMessages;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.domain.OrderItem;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Component
public class OrderConfirmationMessageFactory {

  private final CustomerMessages messages;
  private final String shopName;

  public OrderConfirmationMessageFactory(
    CustomerMessages messages,
    @Value("${lilimi.shop.name:Lilimi Studio}") String shopName
  ) {
    this.messages = messages;
    this.shopName = shopName;
  }

  public OrderConfirmationMessage create(
    Order order,
    List<OrderItem> items
  ) {
    Objects.requireNonNull(order, "Order is required");
    Objects.requireNonNull(items, "Order items are required");
    Objects.requireNonNull(order.getId(), "Saved order is required");

    if (items.isEmpty()) {
      throw new IllegalArgumentException(
        "Order items must not be empty"
      );
    }

    String language = order.getLanguage();
    boolean polish = "pl".equals(language);
    var text = new StringBuilder();

    text.append(messages.text(
      language,
      "mail.order.received.thanks",
      shopName
    )).append("\n\n");

    line(
      text,
      messages.text(language, "mail.order.reference"),
      order.getId().toString()
    );

    text.append("\n")
      .append(messages.text(
        language,
        "mail.order.received.notice"
      ))
      .append("\n");

    appendOrderDetails(text, order, items, polish);

    text.append("\n")
      .append(messages.text(
        language,
        "mail.order.received.demo",
        shopName
      ))
      .append("\n\n")
      .append(shopName)
      .append("\n");

    return new OrderConfirmationMessage(
      order.getContact().getEmail(),
      messages.text(
        language,
        "mail.order.received.subject",
        shopName,
        order.getId().toString()
      ),
      text.toString()
    );
  }

  public OrderConfirmationMessage createPurchaseDocument(
    Order order,
    List<OrderItem> items,
    Instant paidAt,
    boolean sandbox,
    String sellerDetails,
    String footer
  ) {
    Objects.requireNonNull(order, "Order is required");
    Objects.requireNonNull(items, "Order items are required");
    Objects.requireNonNull(order.getId(), "Saved order is required");
    Objects.requireNonNull(paidAt, "Payment date is required");

    if (items.isEmpty()) {
      throw new IllegalArgumentException(
        "Order items must not be empty"
      );
    }

    String language = order.getLanguage();
    boolean polish = "pl".equals(language);

    var text = new StringBuilder(
      messages.text(language, "mail.purchase.title")
    ).append("\n\n");

    if (sandbox) {
      text.append(messages.text(
        language,
        "mail.purchase.testMode"
      )).append("\n\n");
    }

    detailLine(
      text,
      language,
      "mail.order.reference",
      order.getId().toString()
    );

    var dateFormat = DateTimeFormatter
      .ofPattern("yyyy-MM-dd HH:mm:ss XXX")
      .withZone(ZoneId.of("Europe/Warsaw"));

    detailLine(
      text,
      language,
      "mail.purchase.orderDate",
      dateFormat.format(order.getCreatedAt())
    );

    detailLine(
      text,
      language,
      "mail.purchase.paymentDate",
      dateFormat.format(paidAt)
    );

    detailLine(
      text,
      language,
      "mail.purchase.paymentStatus",
      messages.text(language, "mail.purchase.confirmed")
    );

    text.append("\n")
      .append(messages.text(
        language,
        "mail.purchase.sellerHeading"
      ))
      .append("\n")
      .append(sellerDetails)
      .append("\n");

    appendOrderDetails(text, order, items, polish);

    if (footer != null && !footer.isBlank()) {
      text.append("\n").append(footer).append("\n");
    }

    return new OrderConfirmationMessage(
      order.getContact().getEmail(),
      messages.text(
        language,
        "mail.purchase.subject",
        shopName,
        order.getId().toString()
      ),
      text.toString()
    );
  }

  public PurchaseDocumentData createPurchaseDocumentData(
    Order order,
    List<OrderItem> items,
    Instant paidAt,
    boolean sandbox,
    String sellerDetails,
    String footer,
    String paymentMethod
  ) {
    Objects.requireNonNull(order.getId(), "Saved order is required");
    Objects.requireNonNull(paidAt, "Payment date is required");

    if (items.isEmpty()) {
      throw new IllegalArgumentException("Order items must not be empty");
    }

    boolean polish = "pl".equals(order.getLanguage());
    var zone = ZoneId.of("Europe/Warsaw");
    var dateFormat = DateTimeFormatter
      .ofPattern("yyyy-MM-dd HH:mm")
      .withZone(zone);

    var rows = items.stream().map(item -> {
      var details = new java.util.ArrayList<String>();

      if ("sweatshirt".equals(item.getKind())) {
        addDocumentDetail(details,
          polish ? "Wzór haftu" : "Embroidery pattern",
          item.getPatternName());
        addDocumentDetail(details,
          polish ? "Krój" : "Fit",
          translate(item.getFit(), polish));
        addDocumentDetail(details,
          polish ? "Rozmiar" : "Size",
          item.getSize());
        addDocumentDetail(details,
          polish ? "Kolor" : "Colour",
          translate(item.getColor(), polish));
        addDocumentDetail(details,
          polish ? "Haft" : "Embroidery",
          translate(item.getEmbroideryOptionId(), polish));
      }

      addDocumentDetail(details,
        polish ? "Wariant" : "Variant",
        item.getPhysicalOptions());

      return new PurchaseDocumentData.Item(
        singleLine(item.getProductName()),
        details,
        item.getQuantity(),
        item.getVatRate() == null ? "—" : money(
          pl.lilimi.order.domain.VatAmounts.of(item.getUnitPriceInGrosz(), item.getVatRate()).net(), order, polish),
        money(item.getLineTotalInGrosz(), order, polish),
        item.getNetTotalInGrosz() == null ? "—" : money(item.getNetTotalInGrosz(), order, polish),
        item.getVatRate() == null ? "—" : item.getVatRate() + "%",
        item.getVatTotalInGrosz() == null ? "—" : money(item.getVatTotalInGrosz(), order, polish)
      );
    }).toList();

    var documentRows = new java.util.ArrayList<>(rows);
    var deliveryTaxes = pl.lilimi.order.domain.VatAmounts.delivery(order.getDeliveryPriceInGrosz(), items);
    var taxGroups = new java.util.TreeMap<Integer, long[]>();
    boolean taxKnown = items.stream().allMatch(item -> item.getVatRate() != null)
      && (order.getDeliveryPriceInGrosz() == 0 || !deliveryTaxes.isEmpty());
    if (taxKnown) {
      for (var item : items) {
        var group = taxGroups.computeIfAbsent(item.getVatRate(), ignored -> new long[3]);
        group[0] = Math.addExact(group[0], item.getNetTotalInGrosz());
        group[1] = Math.addExact(group[1], item.getVatTotalInGrosz());
        group[2] = Math.addExact(group[2], item.getLineTotalInGrosz());
      }
      for (var tax : deliveryTaxes) {
        var group = taxGroups.computeIfAbsent(tax.rate(), ignored -> new long[3]);
        group[0] = Math.addExact(group[0], tax.net());
        group[1] = Math.addExact(group[1], tax.vat());
        group[2] = Math.addExact(group[2], tax.gross());
        documentRows.add(new PurchaseDocumentData.Item(polish ? "Dostawa" : "Delivery", List.of(), 1,
          money(tax.net(), order, polish), money(tax.gross(), order, polish),
          money(tax.net(), order, polish), tax.rate() + "%", money(tax.vat(), order, polish)));
      }
    }
    var taxes = taxGroups.entrySet().stream().map(entry -> new PurchaseDocumentData.TaxLine(
      entry.getKey() + "%", money(entry.getValue()[0], order, polish),
      money(entry.getValue()[1], order, polish), money(entry.getValue()[2], order, polish))).toList();
    String netTotal = taxKnown ? money(taxGroups.values().stream()
      .mapToLong(group -> group[0]).reduce(0L, Math::addExact), order, polish) : null;

    var deliveryDetails = new java.util.ArrayList<String>();
    var delivery = order.getDelivery();

    if ("courier".equals(delivery.getKind())) {
      addDocumentDetail(deliveryDetails,
        polish ? "Przewoźnik" : "Courier",
        translate(delivery.getMethodId(), polish));
      addDocumentDetail(deliveryDetails,
        polish ? "Adres" : "Address",
        delivery.getAddressLine1());
      addDocumentDetail(deliveryDetails,
        polish ? "Dodatkowe dane" : "Address details",
        delivery.getAddressLine2());
      addDocumentDetail(deliveryDetails,
        polish ? "Kod pocztowy" : "Postal code",
        delivery.getPostalCode());
      addDocumentDetail(deliveryDetails,
        polish ? "Miejscowość" : "City",
        delivery.getCity());
      addDocumentDetail(deliveryDetails,
        polish ? "Kraj" : "Country",
        delivery.getCountryCode());
    } else {
      deliveryDetails.add(polish
        ? "Produkty cyfrowe — bez dostawy kurierskiej."
        : "Digital products — no courier delivery.");
    }

    String documentNumber = "LILIMI/"
      + paidAt.atZone(zone).getYear()
      + "/" + order.getId();

    return new PurchaseDocumentData(
      polish,
      sandbox,
      documentNumber,
      order.getId().toString(),
      dateFormat.format(order.getCreatedAt()),
      dateFormat.format(paidAt),
      paymentMethod,
      sellerDetails,
      "contact@lilimistudio.com",
      order.getContact().getFullName(),
      order.getContact().getEmail(),
      documentRows,
      money(order.getSubtotalInGrosz(), order, polish),
      money(order.getDeliveryPriceInGrosz(), order, polish),
      money(order.getTotalInGrosz(), order, polish),
      deliveryDetails,
      footer,
      netTotal,
      taxes
    );
  }

  private static void addDocumentDetail(
    List<String> details,
    String label,
    String value
  ) {
    if (value != null && !value.isBlank()) {
      details.add(label + ": " + singleLine(value));
    }
  }

  private void appendOrderDetails(
    StringBuilder text,
    Order order,
    List<OrderItem> items,
    boolean polish
  ) {
    String language = order.getLanguage();

    text.append("\n")
      .append(messages.text(language, "order.items.heading"))
      .append("\n");

    for (var item : items) {
      text.append("\n")
        .append(item.getPosition())
        .append(". ")
        .append(singleLine(item.getProductName()))
        .append("\n");

      if ("sweatshirt".equals(item.getKind())) {
        detailLine(text, language, "order.item.pattern",
          item.getPatternName());
        detailLine(text, language, "order.item.fit",
          translate(item.getFit(), polish));
        detailLine(text, language, "order.item.size",
          item.getSize());
        detailLine(text, language, "order.item.color",
          translate(item.getColor(), polish));
        detailLine(text, language, "order.item.embroidery",
          translate(item.getEmbroideryOptionId(), polish));
      }

      detailLine(text, language, "order.item.variant",
        item.getPhysicalOptions());
      detailLine(text, language, "order.item.quantity",
        Integer.toString(item.getQuantity()));
      detailLine(text, language, "order.item.unitPrice",
        money(item.getUnitPriceInGrosz(), order, polish));
      detailLine(text, language, "order.item.total",
        money(item.getLineTotalInGrosz(), order, polish));
    }

    text.append("\n")
      .append(messages.text(language, "order.summary.heading"))
      .append("\n");

    detailLine(text, language, "order.summary.items",
      money(order.getSubtotalInGrosz(), order, polish));
    detailLine(text, language, "order.summary.delivery",
      money(order.getDeliveryPriceInGrosz(), order, polish));
    detailLine(text, language, "order.summary.total",
      money(order.getTotalInGrosz(), order, polish));

    text.append("\n")
      .append(messages.text(language, "order.contact.heading"))
      .append("\n");

    var contact = order.getContact();

    detailLine(text, language, "order.contact.name",
      contact.getFullName());
    detailLine(text, language, "order.contact.email",
      contact.getEmail());
    detailLine(text, language, "order.contact.phone",
      contact.getPhone());

    var delivery = order.getDelivery();

    if ("courier".equals(delivery.getKind())) {
      text.append("\n")
        .append(messages.text(language, "order.delivery.heading"))
        .append("\n");

      detailLine(text, language, "order.delivery.courier",
        translate(delivery.getMethodId(), polish));
      detailLine(text, language, "order.delivery.address",
        delivery.getAddressLine1());
      detailLine(text, language, "order.delivery.addressDetails",
        delivery.getAddressLine2());
      detailLine(text, language, "order.delivery.postalCode",
        delivery.getPostalCode());
      detailLine(text, language, "order.delivery.city",
        delivery.getCity());
      detailLine(text, language, "order.delivery.country",
        "PL".equals(delivery.getCountryCode())
          ? messages.text(language, "order.delivery.poland")
          : delivery.getCountryCode());
    } else {
      text.append("\n")
        .append(messages.text(language, "order.delivery.digitalOnly"))
        .append("\n");
    }
  }

  private void detailLine(
    StringBuilder text,
    String language,
    String key,
    String value
  ) {
    line(text, messages.text(language, key), value);
  }

  private static void line(
    StringBuilder text,
    String label,
    String value
  ) {
    if (value == null || value.isBlank()) {
      return;
    }

    text.append(label)
      .append(": ")
      .append(singleLine(value))
      .append("\n");
  }

  private static String singleLine(String value) {
    return value.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", " ")
      .strip();
  }

  private static String money(
    long amountInGrosz,
    Order order,
    boolean polish
  ) {
    var locale = polish
      ? Locale.forLanguageTag("pl-PL")
      : Locale.UK;

    var format = NumberFormat.getNumberInstance(locale);
    format.setMinimumFractionDigits(2);
    format.setMaximumFractionDigits(2);

    return format.format(BigDecimal.valueOf(amountInGrosz, 2))
      + " " + order.getCurrency();
  }

  private String translate(String value, boolean polish) {
    if (value == null) {
      return null;
    }

    String key = switch (value) {
      case "women" -> "variant.fit.women";
      case "men" -> "variant.fit.men";
      case "children" -> "variant.fit.children";

      case "black" -> "variant.color.black";
      case "white" -> "variant.color.white";
      case "navy" -> "variant.color.navy";
      case "grey", "gray" -> "variant.color.grey";
      case "beige" -> "variant.color.beige";

      case "small-front" -> "variant.embroidery.smallFront";
      case "large-back" -> "variant.embroidery.largeBack";

      case "dhl-courier" -> "delivery.method.dhl";
      case "dpd-courier" -> "delivery.method.dpd";
      case "inpost-courier" -> "delivery.method.inpost";

      default -> null;
    };

    return key == null
      ? value
      : messages.text(polish ? "pl" : "en", key);
  }

  public OrderConfirmationMessage createPurchaseEmail(
    Order order,
    List<OrderItem> items,
    Instant paidAt,
    boolean sandbox,
    String sellerDetails,
    String footer,
    String paymentMethod,
    String downloadSection
  ) {
    var confirmation = createPurchaseDocument(
      order,
      items,
      paidAt,
      sandbox,
      sellerDetails,
      footer
    );

    var text = new StringBuilder(confirmation.text());

    detailLine(
      text,
      order.getLanguage(),
      "mail.purchase.paymentMethod",
      paymentMethod
    );

    if (downloadSection != null && !downloadSection.isBlank()) {
      text.append("\n")
        .append(downloadSection)
        .append("\n");
    }

    return new OrderConfirmationMessage(
      confirmation.recipient(),
      confirmation.subject(),
      text.toString()
    );
  }
}
