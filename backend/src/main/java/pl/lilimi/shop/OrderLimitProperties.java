package pl.lilimi.shop;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "lilimi.shop.order-limits")
public record OrderLimitProperties(
  @Positive int maxItemQuantity,
  @Positive int maxTotalQuantity
) {

  @AssertTrue(
    message = "Default item quantity limit must not exceed the total order quantity limit"
  )
  public boolean isQuantityLimitConsistent() {
    return maxItemQuantity <= maxTotalQuantity;
  }
}
