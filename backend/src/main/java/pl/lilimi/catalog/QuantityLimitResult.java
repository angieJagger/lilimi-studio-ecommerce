package pl.lilimi.catalog;

import java.util.Objects;

public record QuantityLimitResult(
  int maxQuantity,
  QuantityLimitReason reason
) {

  public QuantityLimitResult {
    if (maxQuantity < 0) {
      throw new IllegalArgumentException(
        "Maximum quantity must not be negative"
      );
    }

    Objects.requireNonNull(reason, "Quantity limit reason is required");
  }
}
