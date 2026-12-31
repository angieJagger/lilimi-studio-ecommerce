package pl.lilimi.order.application;

import org.springframework.stereotype.Component;

import pl.lilimi.catalog.OrderQuantityPolicy;
import pl.lilimi.catalog.Product;
import pl.lilimi.order.api.OrderItemRequest;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Component
public final class OrderQuantityValidator {

  private final OrderQuantityPolicy policy;

  public OrderQuantityValidator(OrderQuantityPolicy policy) {
    this.policy = policy;
  }

  public void validate(
    List<OrderItemRequest> items,
    Map<String, Product> physicalProducts
  ) {
    var quantities = OrderQuantities.from(items);

    validateTotalQuantity(quantities.total());

    var validatedProducts = new HashSet<String>();

    for (var item : items) {
      String productId = item.productId();

      if (!validatedProducts.add(productId)) {
        continue;
      }

      long requestedQuantity = quantities.byProduct().get(productId);

      int maxQuantity = switch (item) {
        case OrderItemRequest.Digital _ ->
          OrderQuantityPolicy.DIGITAL_PRODUCT_QUANTITY;
        case OrderItemRequest.Physical _,
             OrderItemRequest.Sweatshirt _ ->
          physicalProductLimit(productId, physicalProducts);
      };

      if (requestedQuantity > maxQuantity) {
        throw new OrderProductQuantityLimitException(
          productId,
          maxQuantity,
          requestedQuantity
        );
      }
    }
  }

  private void validateTotalQuantity(long requestedQuantity) {
    int maxQuantity = policy.totalLimit();

    if (requestedQuantity > maxQuantity) {
      throw new OrderTotalQuantityLimitException(
        maxQuantity,
        requestedQuantity
      );
    }
  }

  private int physicalProductLimit(
    String productId,
    Map<String, Product> physicalProducts
  ) {
    var product = physicalProducts.get(productId);

    if (product == null) {
      throw new OrderProductUnavailableException(productId);
    }

    return policy.productLimit(product);
  }
}
