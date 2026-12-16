package pl.lilimi.order.application;

public class OrderPriceChangedException extends RuntimeException {
  private final long totalInGrosz;

  public OrderPriceChangedException(long totalInGrosz) {
    super("Order total changed since checkout review");
    this.totalInGrosz = totalInGrosz;
  }

  public long getTotalInGrosz() {
    return totalInGrosz;
  }
}
