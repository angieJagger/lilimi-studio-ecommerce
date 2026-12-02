package pl.lilimi.order.application;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;

import org.springframework.stereotype.Component;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.domain.OrderItem;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Component
public class OrderConfirmationMessageFactory {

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

    boolean polish = "pl".equals(order.getLanguage());
    var text = new StringBuilder();

    text.append(polish
      ? "Dziękujemy za złożenie zamówienia w Lilimi Studio.\n\n"
      : "Thank you for placing an order with Lilimi Studio.\n\n"
    );

    line(
      text,
      polish ? "Numer zamówienia" : "Order reference",
      order.getId().toString()
    );

    text.append(polish
      ? "\nOtrzymaliśmy Twoje zamówienie. "
      + "Ta wiadomość nie jest potwierdzeniem płatności.\n"
      : "\nWe have received your order. "
      + "This email is not a payment confirmation.\n"
    );

    appendOrderDetails(text, order, items, polish);

    text.append(polish
      ? "\nLilimi Studio działa obecnie w wersji demonstracyjnej. "
      + "Płatności są symulowane w Stripe Sandbox. Link do plików cyfrowych "
      + "otrzymasz po potwierdzeniu płatności testowej.\n"
      : "\nLilimi Studio is currently a demonstration application. "
      + "Payments are simulated in Stripe Sandbox. Digital download links "
      + "are sent after the test payment is confirmed.\n"
    );

    text.append("\nLilimi Studio\n");

    return new OrderConfirmationMessage(
      order.getContact().getEmail(),
      polish
        ? "Lilimi Studio — przyjęliśmy zamówienie " + order.getId()
        : "Lilimi Studio — order received " + order.getId(),
      text.toString()
    );
  }


  public OrderConfirmationMessage createPurchaseDocument(
    Order order, List<OrderItem> items, Instant paidAt,
    boolean sandbox, String sellerDetails, String footer
  ) {
    Objects.requireNonNull(order.getId(), "Saved order is required");
    Objects.requireNonNull(paidAt, "Payment date is required");
    if (items.isEmpty()) {
      throw new IllegalArgumentException("Order items must not be empty");
    }
    boolean polish = "pl".equals(order.getLanguage());
    var title = polish ? "Potwierdzenie zakupu" : "Purchase confirmation";
    var text = new StringBuilder(title).append("\n\n");
    if (sandbox) {
      text.append(polish
        ? "TRYB TESTOWY — płatność Stripe Sandbox\n\n"
        : "TEST MODE — Stripe Sandbox payment\n\n");
    }
    line(text, polish ? "Numer zamówienia" : "Order reference", order.getId().toString());
    var dateFormat = DateTimeFormatter
      .ofPattern("yyyy-MM-dd HH:mm:ss XXX")
      .withZone(ZoneId.of("Europe/Warsaw"));
    line(text, polish ? "Data zamówienia" : "Order date", dateFormat.format(order.getCreatedAt()));
    line(text, polish ? "Data płatności" : "Payment date", dateFormat.format(paidAt));
    line(text, polish ? "Status płatności" : "Payment status", polish ? "Potwierdzona" : "Confirmed");
    text.append(polish ? "\nSPRZEDAWCA\n" : "\nSELLER\n");
    text.append(sellerDetails).append("\n");
    appendOrderDetails(text, order, items, polish);
    if (!footer.isBlank()) {
      text.append("\n").append(footer).append("\n");
    }
    return new OrderConfirmationMessage(order.getContact().getEmail(),
      "Lilimi Studio — " + title + " " + order.getId(), text.toString());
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

  private static void appendOrderDetails(
    StringBuilder text, Order order, List<OrderItem> items, boolean polish
  ) {
    text.append(polish
      ? "\nPRODUKTY\n"
      : "\nITEMS\n"
    );

    for (var item : items) {
      text.append("\n")
        .append(item.getPosition())
        .append(". ")
        .append(singleLine(item.getProductName()))
        .append("\n");

      if ("sweatshirt".equals(item.getKind())) {
        line(
          text,
          polish ? "Wzór haftu" : "Embroidery pattern",
          item.getPatternName()
        );

        line(
          text,
          polish ? "Krój" : "Fit",
          translate(item.getFit(), polish)
        );

        line(
          text,
          polish ? "Rozmiar" : "Size",
          item.getSize()
        );

        line(
          text,
          polish ? "Kolor" : "Colour",
          translate(item.getColor(), polish)
        );

        line(
          text,
          polish ? "Haft" : "Embroidery",
          translate(item.getEmbroideryOptionId(), polish)
        );
      }

      if (item.getPhysicalOptions() != null) {
        line(text, polish ? "Wariant" : "Variant", item.getPhysicalOptions());
      }

      line(
        text,
        polish ? "Liczba sztuk" : "Quantity",
        Integer.toString(item.getQuantity())
      );

      line(
        text,
        polish ? "Cena za sztukę" : "Unit price",
        money(item.getUnitPriceInGrosz(), order, polish)
      );

      line(
        text,
        polish ? "Wartość pozycji" : "Item total",
        money(item.getLineTotalInGrosz(), order, polish)
      );
    }

    text.append(polish
      ? "\nPODSUMOWANIE\n"
      : "\nSUMMARY\n"
    );

    line(
      text,
      polish ? "Produkty" : "Items",
      money(order.getSubtotalInGrosz(), order, polish)
    );

    line(
      text,
      polish ? "Dostawa" : "Delivery",
      money(order.getDeliveryPriceInGrosz(), order, polish)
    );

    line(
      text,
      polish ? "Razem" : "Total",
      money(order.getTotalInGrosz(), order, polish)
    );

    text.append(polish
      ? "\nDANE KONTAKTOWE\n"
      : "\nCONTACT DETAILS\n"
    );

    var contact = order.getContact();

    line(
      text,
      polish ? "Imię i nazwisko" : "Full name",
      contact.getFullName()
    );

    line(text, "Email", contact.getEmail());

    line(
      text,
      polish ? "Telefon" : "Phone",
      contact.getPhone()
    );

    var delivery = order.getDelivery();

    if ("courier".equals(delivery.getKind())) {
      text.append(polish
        ? "\nDOSTAWA KURIEREM\n"
        : "\nCOURIER DELIVERY\n"
      );

      line(
        text,
        polish ? "Przewoźnik" : "Courier",
        translate(delivery.getMethodId(), polish)
      );

      line(
        text,
        polish ? "Adres" : "Address",
        delivery.getAddressLine1()
      );

      line(
        text,
        polish ? "Dodatkowe dane adresowe" : "Address details",
        delivery.getAddressLine2()
      );

      line(
        text,
        polish ? "Kod pocztowy" : "Postal code",
        delivery.getPostalCode()
      );

      line(
        text,
        polish ? "Miejscowość" : "City",
        delivery.getCity()
      );

      line(
        text,
        polish ? "Kraj" : "Country",
        "PL".equals(delivery.getCountryCode())
          ? (polish ? "Polska" : "Poland")
          : delivery.getCountryCode()
      );
    } else {
      text.append(polish
        ? "\nZamówienie zawiera wyłącznie produkty cyfrowe "
        + "i nie wymaga dostawy kurierskiej.\n"
        : "\nThis order contains only digital products "
        + "and does not require courier delivery.\n"
      );
    }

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

  private static String translate(String value, boolean polish) {
    if (value == null) {
      return null;
    }

    return switch (value) {
      case "women" -> polish ? "Damski" : "Women's";
      case "men" -> polish ? "Męski" : "Men's";
      case "children" -> polish ? "Dziecięcy" : "Children's";
      case "black" -> polish ? "Czarny" : "Black";
      case "white" -> polish ? "Biały" : "White";
      case "navy" -> polish ? "Granatowy" : "Navy";
      case "grey", "gray" -> polish ? "Szary" : "Grey";
      case "beige" -> polish ? "Beżowy" : "Beige";
      case "small-front" ->
        polish ? "Mały haft z przodu" : "Small front embroidery";
      case "large-back" ->
        polish ? "Duży haft z tyłu" : "Large back embroidery";
      case "dhl-courier" -> "DHL";
      case "dpd-courier" -> "DPD";
      case "inpost-courier" -> "InPost";
      default -> value;
    };
  }
}
