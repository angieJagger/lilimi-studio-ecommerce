package pl.lilimi.catalog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class ProductOrderQuantityLimitTest {

  @Autowired
  private JdbcTemplate jdbc;

  @ParameterizedTest
  @ValueSource(strings = {
    "physical", "sweatshirt", "tshirt", "tote", "digital"
  })
  void shouldDefaultToNullWhenLimitIsNotProvided(String productType) {
    String productId = createProduct(productType);

    assertThat(quantityLimit(productId)).isNull();
  }

  @ParameterizedTest
  @CsvSource({
    "physical, 1",
    "sweatshirt, 30",
    "tshirt, 100",
    "tote, 200"
  })
  void shouldAllowPositiveLimitsForPhysicalProducts(
    String productType,
    int limit
  ) {
    String productId = createProduct(productType);

    updateQuantityLimit(productId, limit);

    assertThat(quantityLimit(productId)).isEqualTo(limit);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1, -100})
  void shouldRejectNonPositiveLimits(int limit) {
    String productId = createProduct("physical");

    assertThatThrownBy(() -> updateQuantityLimit(productId, limit))
      .isInstanceOf(DataIntegrityViolationException.class)
      .hasStackTraceContaining("ck_products_max_order_quantity");
  }

  @Test
  void shouldRejectIndividualLimitForDigitalProduct() {
    String productId = createProduct("digital");

    assertThatThrownBy(() -> updateQuantityLimit(productId, 1))
      .isInstanceOf(DataIntegrityViolationException.class)
      .hasStackTraceContaining("ck_products_max_order_quantity");
  }

  @Test
  void shouldAllowRemovingIndividualLimit() {
    String productId = createProduct("physical");

    updateQuantityLimit(productId, 25);
    updateQuantityLimit(productId, null);

    assertThat(quantityLimit(productId)).isNull();
  }

  private String createProduct(String productType) {
    String productId = UUID.randomUUID().toString();

    jdbc.update(
      """
      INSERT INTO products (id, slug, product_type, active)
      VALUES (?, ?, ?, false)
      """,
      productId,
      productId,
      productType
    );

    return productId;
  }

  private void updateQuantityLimit(String productId, Integer limit) {
    jdbc.update(
      """
      UPDATE products
      SET max_order_quantity = ?
      WHERE id = ?
      """,
      limit,
      productId
    );
  }

  private Integer quantityLimit(String productId) {
    return jdbc.queryForObject(
      """
      SELECT max_order_quantity
      FROM products
      WHERE id = ?
      """,
      Integer.class,
      productId
    );
  }
}
