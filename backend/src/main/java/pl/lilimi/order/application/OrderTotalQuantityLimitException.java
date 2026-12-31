package pl.lilimi.order.application;

public final class OrderTotalQuantityLimitException
  extends RuntimeException {

  private final int maxQuantity;
  private final long requestedQuantity;

  public OrderTotalQuantityLimitException(
    int maxQuantity,
    long requestedQuantity
  ) {
    super("Total order quantity limit exceeded");

    this.maxQuantity = maxQuantity;
    this.requestedQuantity = requestedQuantity;
  }

  public int getMaxQuantity() {
    return maxQuantity;
  }

  public long getRequestedQuantity() {
    return requestedQuantity;
  }
}
