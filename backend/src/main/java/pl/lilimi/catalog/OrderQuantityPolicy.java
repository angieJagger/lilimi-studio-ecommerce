package pl.lilimi.catalog;

import org.springframework.stereotype.Component;

import pl.lilimi.shop.OrderLimitProperties;

import java.util.Objects;

@Component
public final class OrderQuantityPolicy {

  public static final int DIGITAL_PRODUCT_QUANTITY = 1;

  private final OrderLimitProperties limits;

  public OrderQuantityPolicy(OrderLimitProperties limits) {
    this.limits = limits;
  }

  public int productLimit(Product product) {
    Objects.requireNonNull(product, "Product is required");

    if (product.getProductType() == ProductType.DIGITAL) {
      return DIGITAL_PRODUCT_QUANTITY;
    }

    int configuredLimit = Objects.requireNonNullElse(
      product.getMaxOrderQuantity(),
      limits.maxItemQuantity()
    );

    return Math.min(configuredLimit, limits.maxTotalQuantity());
  }

  public int availableQuantity(Product product, Integer stockQuantity) {
    return availableQuantity(product, stockQuantity, 0);
  }

  public int availableQuantity(
    Product product,
    Integer stockQuantity,
    long otherStockQuantity
  ) {
    return resolveQuantityLimit(
      product, stockQuantity, otherStockQuantity
    ).maxQuantity();
  }

  public QuantityLimitResult resolveQuantityLimit(
    Product product,
    Integer stockQuantity,
    long otherStockQuantity
  ) {
    if (otherStockQuantity < 0) {
      throw new IllegalArgumentException(
        "Other stock quantity must not be negative"
      );
    }

    if (stockQuantity != null && stockQuantity < 0) {
      throw new IllegalArgumentException(
        "Stock quantity must not be negative"
      );
    }

    int remainingLimit = (int) Math.max(
      0L,
      productLimit(product) - otherStockQuantity
    );

    if (stockQuantity != null && stockQuantity <= remainingLimit) {
      return new QuantityLimitResult(
        stockQuantity,
        QuantityLimitReason.INSUFFICIENT_STOCK
      );
    }

    return new QuantityLimitResult(
      remainingLimit,
      QuantityLimitReason.PRODUCT_LIMIT
    );
  }

  public int totalLimit() {
    return limits.maxTotalQuantity();
  }
}
