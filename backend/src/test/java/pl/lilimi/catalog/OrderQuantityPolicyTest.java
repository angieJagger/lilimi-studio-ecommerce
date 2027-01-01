package pl.lilimi.catalog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import pl.lilimi.shop.OrderLimitProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderQuantityPolicyTest {

  private final OrderQuantityPolicy policy =
    new OrderQuantityPolicy(new OrderLimitProperties(100, 500));

  @ParameterizedTest
  @EnumSource(
    value = ProductType.class,
    names = "DIGITAL",
    mode = EnumSource.Mode.EXCLUDE
  )
  void shouldUseDefaultLimitForPhysicalProducts(ProductType type) {
    var product = createProduct(type);

    assertThat(policy.productLimit(product)).isEqualTo(100);
  }

  @Test
  void shouldLimitDigitalProductToOne() {
    var product = createProduct(ProductType.DIGITAL);

    assertThat(policy.productLimit(product)).isOne();
  }

  @ParameterizedTest
  @CsvSource({
    "1, 1",
    "30, 30",
    "100, 100",
    "200, 200",
    "500, 500",
    "800, 500"
  })
  void shouldRespectIndividualLimitAndTotalOrderLimit(
    int individualLimit,
    int expectedLimit
  ) {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(individualLimit);

    assertThat(policy.productLimit(product))
      .isEqualTo(expectedLimit);
  }

  @ParameterizedTest
  @CsvSource({
    "0, 0",
    "1, 1",
    "15, 15",
    "30, 30",
    "250, 30"
  })
  void shouldRespectAvailableStock(
    int stockQuantity,
    int expectedQuantity
  ) {
    var product = createProduct(ProductType.SWEATSHIRT);
    product.changeMaxOrderQuantity(30);

    assertThat(policy.availableQuantity(product, stockQuantity))
      .isEqualTo(expectedQuantity);
  }

  @Test
  void shouldRespectDefaultLimitWithoutStockTracking() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThat(policy.availableQuantity(product, null))
      .isEqualTo(100);
  }

  @Test
  void shouldRespectIndividualLimitWithoutStockTracking() {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(25);

    assertThat(policy.availableQuantity(product, null))
      .isEqualTo(25);
  }

  @Test
  void shouldRejectNegativeStockQuantity() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatThrownBy(() -> policy.availableQuantity(product, -1))
      .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @CsvSource({
    "100, 12, 18",
    "5, 12, 5",
    "100, 30, 0",
    "100, 35, 0",
    "100, 0, 30",
    "0, 10, 0",
    "10, 29, 1"
  })
  void shouldRespectOtherStockQuantitiesOfTheSameProduct(
    int stockQuantity,
    long otherStockQuantity,
    int expectedQuantity
  ) {
    var product = createProduct(ProductType.SWEATSHIRT);
    product.changeMaxOrderQuantity(30);

    assertThat(policy.availableQuantity(
      product, stockQuantity, otherStockQuantity
    )).isEqualTo(expectedQuantity);
  }

  @Test
  void shouldSubtractOtherQuantitiesFromDefaultProductLimit() {
    var product = createProduct(ProductType.SWEATSHIRT);

    assertThat(policy.availableQuantity(product, 200, 40))
      .isEqualTo(60);
  }

  @Test
  void shouldRespectRemainingLimitWithoutStockTracking() {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(30);

    assertThat(policy.availableQuantity(product, null, 12))
      .isEqualTo(18);
  }

  @Test
  void shouldRejectNegativeOtherStockQuantity() {
    var product = createProduct(ProductType.SWEATSHIRT);

    assertThatThrownBy(() ->
      policy.availableQuantity(product, 100, -1)
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldHandleOtherStockQuantityExceedingIntegerRange() {
    var product = createProduct(ProductType.SWEATSHIRT);

    assertThat(policy.availableQuantity(product, 100, Long.MAX_VALUE))
      .isZero();
  }

  @ParameterizedTest
  @CsvSource({
    "30, 0, 10, 10, INSUFFICIENT_STOCK",
    "30, 0, 100, 30, PRODUCT_LIMIT",
    "30, 20, 100, 10, PRODUCT_LIMIT",
    "30, 30, 100, 0, PRODUCT_LIMIT",
    "30, 35, 100, 0, PRODUCT_LIMIT",
    "30, 0, 0, 0, INSUFFICIENT_STOCK",
    "30, 20, 10, 10, INSUFFICIENT_STOCK",
    "30, 30, 0, 0, INSUFFICIENT_STOCK",
    "30, 0, 30, 30, INSUFFICIENT_STOCK"
  })
  void shouldResolveQuantityLimitReason(
    int productLimit,
    long otherStockQuantity,
    int stockQuantity,
    int expectedQuantity,
    QuantityLimitReason expectedReason
  ) {
    var product = createProduct(ProductType.SWEATSHIRT);
    product.changeMaxOrderQuantity(productLimit);

    var result = policy.resolveQuantityLimit(
      product, stockQuantity, otherStockQuantity
    );

    assertThat(result).isEqualTo(
      new QuantityLimitResult(expectedQuantity, expectedReason)
    );
  }

  @Test
  void shouldReportProductLimitWithoutStockTracking() {
    var product = createProduct(ProductType.PHYSICAL);

    var result = policy.resolveQuantityLimit(product, null, 0);

    assertThat(result).isEqualTo(
      new QuantityLimitResult(100, QuantityLimitReason.PRODUCT_LIMIT)
    );
  }

  @Test
  void shouldReportProductLimitForDigitalProduct() {
    var product = createProduct(ProductType.DIGITAL);

    var result = policy.resolveQuantityLimit(product, null, 0);

    assertThat(result).isEqualTo(
      new QuantityLimitResult(1, QuantityLimitReason.PRODUCT_LIMIT)
    );
  }

  @Test
  void shouldRejectNegativeMaximumQuantityInResult() {
    assertThatThrownBy(() ->
      new QuantityLimitResult(-1, QuantityLimitReason.PRODUCT_LIMIT)
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRejectMissingQuantityLimitReason() {
    assertThatThrownBy(() ->
      new QuantityLimitResult(10, null)
    ).isInstanceOf(NullPointerException.class);
  }

  @Test
  void shouldReturnConfiguredTotalLimit() {
    assertThat(policy.totalLimit()).isEqualTo(500);
  }

  @Test
  void shouldUseLimitsConfiguredForAnotherShop() {
    var customPolicy =
      new OrderQuantityPolicy(new OrderLimitProperties(20, 80));

    var product = createProduct(ProductType.PHYSICAL);

    assertThat(customPolicy.productLimit(product)).isEqualTo(20);
    assertThat(customPolicy.totalLimit()).isEqualTo(80);
  }

  private Product createProduct(ProductType type) {
    return Product.createDraft(
      "test-product",
      "TEST-001",
      type
    );
  }
}
