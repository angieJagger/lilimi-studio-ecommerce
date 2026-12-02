package pl.lilimi.order.application;

public final class PaymentMethodLabel {

  private PaymentMethodLabel() {
  }

  public static String of(String type, boolean polish) {
    if (type == null || type.isBlank()) {
      return polish
        ? "Szczegóły metody niedostępne"
        : "Payment method details unavailable";
    }

    return switch (type) {
      case "card" -> polish ? "Karta płatnicza" : "Card";
      case "blik" -> "BLIK";
      case "p24" -> "Przelewy24";
      case "customer_balance" -> polish
        ? "Saldo klienta / przelew bankowy"
        : "Customer balance / bank transfer";
      case "paypal" -> "PayPal";
      case "klarna" -> "Klarna";
      default -> polish
        ? "Inna metoda płatności"
        : "Other payment method";
    };
  }
}
