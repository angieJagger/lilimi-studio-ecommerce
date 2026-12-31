package pl.lilimi.order.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import pl.lilimi.catalog.OrderQuantityPolicy;
import pl.lilimi.catalog.Product;
import pl.lilimi.catalog.ProductType;
import pl.lilimi.order.api.OrderItemRequest;
import pl.lilimi.order.api.SweatshirtConfigurationRequest;
import pl.lilimi.shop.OrderLimitProperties;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderQuantityValidatorTest {

  private final OrderQuantityValidator validator =
    new OrderQuantityValidator(
      new OrderQuantityPolicy(new OrderLimitProperties(100, 500))
    );

  @ParameterizedTest
  @ValueSource(ints = {1, 50, 99, 100})
  void shouldAcceptQuantityWithinDefaultProductLimit(int quantity) {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatCode(() -> validator.validate(
      List.of(physical(product, "black", quantity)),
      Map.of(product.getId(), product)
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldRejectQuantityAboveDefaultProductLimit() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatThrownBy(() -> validator.validate(
      List.of(physical(product, "black", 101)),
      Map.of(product.getId(), product)
    )).isInstanceOfSatisfying(
      OrderProductQuantityLimitException.class,
      exception -> {
        assertThat(exception.getProductId()).isEqualTo(product.getId());
        assertThat(exception.getMaxQuantity()).isEqualTo(100);
        assertThat(exception.getRequestedQuantity()).isEqualTo(101L);
      }
    );
  }

  @Test
  void shouldRespectLowerIndividualProductLimit() {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(20);

    assertThatThrownBy(() -> validator.validate(
      List.of(physical(product, "black", 21)),
      Map.of(product.getId(), product)
    )).isInstanceOfSatisfying(
      OrderProductQuantityLimitException.class,
      exception -> {
        assertThat(exception.getMaxQuantity()).isEqualTo(20);
        assertThat(exception.getRequestedQuantity()).isEqualTo(21L);
      }
    );
  }

  @Test
  void shouldAllowIndividualLimitAboveDefaultProductLimit() {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeMaxOrderQuantity(200);

    assertThatCode(() -> validator.validate(
      List.of(physical(product, "black", 200)),
      Map.of(product.getId(), product)
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldRejectCombinedQuantityOfDifferentProductOptions() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatThrownBy(() -> validator.validate(
      List.of(
        physical(product, "black", 60),
        physical(product, "white", 45)
      ),
      Map.of(product.getId(), product)
    )).isInstanceOfSatisfying(
      OrderProductQuantityLimitException.class,
      exception -> {
        assertThat(exception.getProductId()).isEqualTo(product.getId());
        assertThat(exception.getMaxQuantity()).isEqualTo(100);
        assertThat(exception.getRequestedQuantity()).isEqualTo(105L);
      }
    );
  }

  @Test
  void shouldRejectCombinedQuantityOfSweatshirtVariants() {
    var product = createProduct(ProductType.SWEATSHIRT);

    assertThatThrownBy(() -> validator.validate(
      List.of(
        sweatshirt(product, "pattern-a", "M", 40),
        sweatshirt(product, "pattern-b", "L", 35),
        sweatshirt(product, "pattern-c", "XL", 30)
      ),
      Map.of(product.getId(), product)
    )).isInstanceOfSatisfying(
      OrderProductQuantityLimitException.class,
      exception -> {
        assertThat(exception.getProductId()).isEqualTo(product.getId());
        assertThat(exception.getMaxQuantity()).isEqualTo(100);
        assertThat(exception.getRequestedQuantity()).isEqualTo(105L);
      }
    );
  }

  @Test
  void shouldAcceptCombinedQuantityAtProductLimit() {
    var product = createProduct(ProductType.SWEATSHIRT);

    assertThatCode(() -> validator.validate(
      List.of(
        sweatshirt(product, "pattern-a", "M", 60),
        sweatshirt(product, "pattern-b", "L", 40)
      ),
      Map.of(product.getId(), product)
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldAcceptSingleDigitalProduct() {
    assertThatCode(() -> validator.validate(
      List.of(new OrderItemRequest.Digital("pattern-a", 1)),
      Map.of()
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldRejectRepeatedDigitalProduct() {
    assertThatThrownBy(() -> validator.validate(
      List.of(
        new OrderItemRequest.Digital("pattern-a", 1),
        new OrderItemRequest.Digital("pattern-a", 1)
      ),
      Map.of()
    )).isInstanceOfSatisfying(
      OrderProductQuantityLimitException.class,
      exception -> {
        assertThat(exception.getProductId()).isEqualTo("pattern-a");
        assertThat(exception.getMaxQuantity()).isOne();
        assertThat(exception.getRequestedQuantity()).isEqualTo(2L);
      }
    );
  }

  @Test
  void shouldAcceptDifferentDigitalProducts() {
    assertThatCode(() -> validator.validate(
      List.of(
        new OrderItemRequest.Digital("pattern-a", 1),
        new OrderItemRequest.Digital("pattern-b", 1)
      ),
      Map.of()
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldAllowSeparatePurchaseOfEmbroideryPattern() {
    var product = createProduct(ProductType.SWEATSHIRT);

    assertThatCode(() -> validator.validate(
      List.of(
        sweatshirt(product, "pattern-a", "M", 10),
        new OrderItemRequest.Digital("pattern-a", 1)
      ),
      Map.of(product.getId(), product)
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldAcceptOrderAtTotalQuantityLimit() {
    var first = createProduct(ProductType.PHYSICAL);
    var second = createProduct(ProductType.PHYSICAL);

    first.changeMaxOrderQuantity(300);
    second.changeMaxOrderQuantity(200);

    assertThatCode(() -> validator.validate(
      List.of(
        physical(first, "black", 300),
        physical(second, "white", 200)
      ),
      Map.of(
        first.getId(), first,
        second.getId(), second
      )
    )).doesNotThrowAnyException();
  }

  @Test
  void shouldRejectOrderAboveTotalQuantityLimit() {
    var first = createProduct(ProductType.PHYSICAL);
    var second = createProduct(ProductType.PHYSICAL);

    first.changeMaxOrderQuantity(300);
    second.changeMaxOrderQuantity(300);

    assertThatThrownBy(() -> validator.validate(
      List.of(
        physical(first, "black", 300),
        physical(second, "white", 201)
      ),
      Map.of(
        first.getId(), first,
        second.getId(), second
      )
    )).isInstanceOfSatisfying(
      OrderTotalQuantityLimitException.class,
      exception -> {
        assertThat(exception.getMaxQuantity()).isEqualTo(500);
        assertThat(exception.getRequestedQuantity()).isEqualTo(501L);
      }
    );
  }

  @Test
  void shouldCheckTotalLimitBeforeProductLimits() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatThrownBy(() -> validator.validate(
      List.of(physical(product, "black", 501)),
      Map.of(product.getId(), product)
    )).isInstanceOf(OrderTotalQuantityLimitException.class);
  }

  @Test
  void shouldRejectUnavailablePhysicalProduct() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatThrownBy(() -> validator.validate(
      List.of(physical(product, "black", 1)),
      Map.of()
    )).isInstanceOf(OrderProductUnavailableException.class);
  }

  @Test
  void shouldHandleAggregatedQuantityBeyondIntegerRange() {
    var product = createProduct(ProductType.PHYSICAL);

    assertThatThrownBy(() -> validator.validate(
      List.of(
        physical(product, "black", Integer.MAX_VALUE),
        physical(product, "white", Integer.MAX_VALUE)
      ),
      Map.of(product.getId(), product)
    )).isInstanceOfSatisfying(
      OrderTotalQuantityLimitException.class,
      exception -> {
        assertThat(exception.getMaxQuantity()).isEqualTo(500);
        assertThat(exception.getRequestedQuantity())
          .isEqualTo(4_294_967_294L);
      }
    );
  }

  @Test
  void shouldNotModifyStockDuringQuantityValidation() {
    var product = createProduct(ProductType.PHYSICAL);
    product.changeStockQuantity(50);

    validator.validate(
      List.of(physical(product, "black", 10)),
      Map.of(product.getId(), product)
    );

    assertThat(product.getStockQuantity()).isEqualTo(50);
  }

  private Product createProduct(ProductType type) {
    return Product.createDraft(
      "test-product",
      "TEST-001",
      type
    );
  }

  private OrderItemRequest.Physical physical(
    Product product,
    String color,
    int quantity
  ) {
    return new OrderItemRequest.Physical(
      product.getId(),
      Map.of("color", color),
      quantity
    );
  }

  private OrderItemRequest.Sweatshirt sweatshirt(
    Product product,
    String patternId,
    String size,
    int quantity
  ) {
    return new OrderItemRequest.Sweatshirt(
      product.getId(),
      patternId,
      new SweatshirtConfigurationRequest(
        "regular",
        size,
        "black",
        "standard"
      ),
      quantity
    );
  }
}
