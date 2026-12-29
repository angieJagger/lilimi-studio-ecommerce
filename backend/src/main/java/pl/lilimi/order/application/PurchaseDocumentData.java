package pl.lilimi.order.application;

import java.util.List;

public record PurchaseDocumentData(
  boolean polish,
  boolean sandbox,
  String documentNumber,
  String orderReference,
  String orderDate,
  String paymentDate,
  String paymentMethod,
  String sellerDetails,
  String sellerEmail,
  String buyerName,
  String buyerEmail,
  List<Item> items,
  String subtotal,
  String deliveryPrice,
  String total,
  List<String> deliveryDetails,
  String footer,
  String netTotal,
  List<TaxLine> taxes
) {
  public PurchaseDocumentData {
    items = List.copyOf(items);
    deliveryDetails = List.copyOf(deliveryDetails);
    taxes = List.copyOf(taxes);
  }

  public record Item(
    String name,
    List<String> details,
    int quantity,
    String unitPrice,
    String total,
    String netTotal,
    String vatRate,
    String vatTotal
  ) {
    public Item {
      details = List.copyOf(details);
    }
  }

  public record TaxLine(String rate, String net, String vat, String gross) {}
}
