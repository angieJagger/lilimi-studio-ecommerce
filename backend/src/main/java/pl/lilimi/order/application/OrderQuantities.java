package pl.lilimi.order.application;

import pl.lilimi.order.api.OrderItemRequest;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

record OrderQuantities(Map<String, Long> byProduct) {

  OrderQuantities {
    byProduct = Collections.unmodifiableMap(
      new LinkedHashMap<>(byProduct)
    );
  }

  static OrderQuantities from(List<OrderItemRequest> items) {
    Objects.requireNonNull(items, "Order items are required");

    var quantities = new LinkedHashMap<String, Long>();

    for (var item : items) {
      Objects.requireNonNull(item, "Order item is required");

      String productId = item.productId();
      Integer quantity = item.quantity();

      if (productId == null || productId.isBlank()) {
        throw new IllegalArgumentException("Product ID is required");
      }

      if (quantity == null || quantity < 1) {
        throw new IllegalArgumentException(
          "Order item quantity must be positive"
        );
      }

      quantities.merge(
        productId,
        quantity.longValue(),
        Math::addExact
      );
    }

    return new OrderQuantities(quantities);
  }

  long total() {
    return byProduct.values().stream()
      .mapToLong(Long::longValue)
      .reduce(0L, Math::addExact);
  }
}
