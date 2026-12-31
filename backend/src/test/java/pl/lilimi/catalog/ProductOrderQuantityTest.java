package pl.lilimi.catalog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductOrderQuantityTest {

  @ParameterizedTest
  @EnumSource(ProductType.class)
  void shouldHaveNoIndividualLimitByDefault(ProductType type) {
    var product = createProduct(type);

    assertThat(product.getMaxOrderQuantity()).isNull();
  }

  @ParameterizedTest
  @EnumSource(
    value = ProductType.class,
    names = "DIGITAL",
    mode = EnumSource.Mode.EXCLUDE
  )
  void shouldAllowIndividualLimitForPhysicalProducts(ProductType type) {
    var product = createProduct(type);

    product.changeMaxOrderQuantity(30);

    assertThat(product.getMaxOrderQuantity()).isEqualTo(30);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 100, 200, 500})
  void shouldAllowPositiveLimits(int quantity) {
    var product = createProduct(ProductType.PHYSICAL);

    product.changeMaxOrderQuantity(quantity);

    assertThat(product.getMaxOrderQuantity()).isEqualTo(quantity);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, -100})
  void shouldRejectInvalidLimitWithoutChangingPreviousValue(int quantity) {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(25);

    assertThatThrownBy(() -> product.changeMaxOrderQuantity(quantity))
      .isInstanceOf(IllegalArgumentException.class);

    assertThat(product.getMaxOrderQuantity()).isEqualTo(25);
  }

  @Test
  void shouldRejectIndividualLimitForDigitalProduct() {
    var product = createProduct(ProductType.DIGITAL);

    assertThatThrownBy(() -> product.changeMaxOrderQuantity(1))
      .isInstanceOf(IllegalStateException.class);

    assertThat(product.getMaxOrderQuantity()).isNull();
  }

  @Test
  void shouldAllowRemovingIndividualLimit() {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(25);

    product.changeMaxOrderQuantity(null);

    assertThat(product.getMaxOrderQuantity()).isNull();
  }

  @Test
  void shouldAllowNullLimitForDigitalProduct() {
    var product = createProduct(ProductType.DIGITAL);

    product.changeMaxOrderQuantity(null);

    assertThat(product.getMaxOrderQuantity()).isNull();
  }

  @Test
  void shouldAllowChangingExistingLimit() {
    var product = createProduct(ProductType.SWEATSHIRT);
    product.changeMaxOrderQuantity(25);

    product.changeMaxOrderQuantity(50);

    assertThat(product.getMaxOrderQuantity()).isEqualTo(50);
  }

  private Product createProduct(ProductType type) {
    return Product.createDraft(
      "test-product",
      "TEST-001",
      type
    );
  }
}
