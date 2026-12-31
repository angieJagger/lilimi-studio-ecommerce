package pl.lilimi.order.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import pl.lilimi.order.api.OrderItemRequest;
import pl.lilimi.order.api.SweatshirtConfigurationRequest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderQuantitiesTest {

  @Test
  void shouldAggregateDifferentOptionsOfTheSameProduct() {
    var quantities = OrderQuantities.from(List.of(
      physical("bag", "black", 40),
      physical("bag", "white", 35),
      physical("bag", "blue", 30)
    ));

    assertThat(quantities.byProduct())
      .containsOnly(Map.entry("bag", 105L));

    assertThat(quantities.total()).isEqualTo(105L);
  }

  @Test
  void shouldAggregateDifferentSweatshirtVariants() {
    var quantities = OrderQuantities.from(List.of(
      sweatshirt("hoodie", "pattern-a", "M", 40),
      sweatshirt("hoodie", "pattern-b", "L", 35),
      sweatshirt("hoodie", "pattern-c", "XL", 30)
    ));

    assertThat(quantities.byProduct())
      .containsOnly(Map.entry("hoodie", 105L));

    assertThat(quantities.total()).isEqualTo(105L);
  }

  @Test
  void shouldNotCountEmbroideryPatternAsSeparateProduct() {
    var quantities = OrderQuantities.from(List.of(
      sweatshirt("hoodie", "pattern-a", "M", 3)
    ));

    assertThat(quantities.byProduct())
      .doesNotContainKey("pattern-a");

    assertThat(quantities.total()).isEqualTo(3L);
  }

  @Test
  void shouldCountSeparatelyPurchasedDigitalPattern() {
    var quantities = OrderQuantities.from(List.of(
      sweatshirt("hoodie", "pattern-a", "M", 3),
      new OrderItemRequest.Digital("pattern-a", 1)
    ));

    assertThat(quantities.byProduct())
      .containsEntry("hoodie", 3L)
      .containsEntry("pattern-a", 1L);

    assertThat(quantities.total()).isEqualTo(4L);
  }

  @Test
  void shouldAggregateRepeatedDigitalProducts() {
    var quantities = OrderQuantities.from(List.of(
      new OrderItemRequest.Digital("pattern-a", 1),
      new OrderItemRequest.Digital("pattern-a", 1)
    ));

    assertThat(quantities.byProduct())
      .containsOnly(Map.entry("pattern-a", 2L));
  }

  @Test
  void shouldPreserveProductOrder() {
    var quantities = OrderQuantities.from(List.of(
      physical("bag", "black", 2),
      physical("shirt", "white", 3),
      physical("bag", "blue", 4)
    ));

    assertThat(quantities.byProduct().keySet())
      .containsExactly("bag", "shirt");

    assertThat(quantities.total()).isEqualTo(9L);
  }

  @Test
  void shouldAggregateBeyondIntegerRange() {
    var quantities = OrderQuantities.from(List.of(
      physical("bag", "black", Integer.MAX_VALUE),
      physical("bag", "white", Integer.MAX_VALUE)
    ));

    assertThat(quantities.total()).isEqualTo(4_294_967_294L);
  }

  @Test
  void shouldReturnEmptyQuantitiesForEmptyList() {
    var quantities = OrderQuantities.from(List.of());

    assertThat(quantities.byProduct()).isEmpty();
    assertThat(quantities.total()).isZero();
  }

  @Test
  void shouldPreventModificationOfAggregatedQuantities() {
    var quantities = OrderQuantities.from(List.of(
      physical("bag", "black", 5)
    ));

    assertThatThrownBy(() ->
      quantities.byProduct().put("bag", 100L)
    ).isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void shouldDefensivelyCopyProvidedMap() {
    var source = new LinkedHashMap<String, Long>();
    source.put("bag", 5L);

    var quantities = new OrderQuantities(source);

    source.put("bag", 100L);

    assertThat(quantities.total()).isEqualTo(5L);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(ints = {0, -1})
  void shouldRejectInvalidQuantity(Integer quantity) {
    var item = new OrderItemRequest.Physical(
      "bag",
      Map.of(),
      quantity
    );

    assertThatThrownBy(() -> OrderQuantities.from(List.of(item)))
      .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   "})
  void shouldRejectInvalidProductId(String productId) {
    var item = new OrderItemRequest.Physical(
      productId,
      Map.of(),
      1
    );

    assertThatThrownBy(() -> OrderQuantities.from(List.of(item)))
      .isInstanceOf(IllegalArgumentException.class);
  }

  private OrderItemRequest.Physical physical(
    String productId,
    String color,
    int quantity
  ) {
    return new OrderItemRequest.Physical(
      productId,
      Map.of("color", color),
      quantity
    );
  }

  private OrderItemRequest.Sweatshirt sweatshirt(
    String productId,
    String patternId,
    String size,
    int quantity
  ) {
    var configuration = new SweatshirtConfigurationRequest(
      "regular",
      size,
      "black",
      "standard"
    );

    return new OrderItemRequest.Sweatshirt(
      productId,
      patternId,
      configuration,
      quantity
    );
  }
}
