package pl.lilimi.order.application;

import java.util.Objects;

public final class OrderProductQuantityLimitException
  extends RuntimeException {

  private final String productId;
  private final int maxQuantity;
  private final long requestedQuantity;

  public OrderProductQuantityLimitException(
    String productId,
    int maxQuantity,
    long requestedQuantity
  ) {
    super("Product order quantity limit exceeded");

    this.productId = Objects.requireNonNull(
      productId,
      "Product ID is required"
    );
    this.maxQuantity = maxQuantity;
    this.requestedQuantity = requestedQuantity;
  }

  public String getProductId() {
    return productId;
  }

  public int getMaxQuantity() {
    return maxQuantity;
  }

  public long getRequestedQuantity() {
    return requestedQuantity;
  }
}
