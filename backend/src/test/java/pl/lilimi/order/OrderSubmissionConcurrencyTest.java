package pl.lilimi.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.DigitalPackageTestData;
import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.catalog.admin.api.UpdateGarmentVariantRequest;
import pl.lilimi.catalog.admin.application.AdminGarmentVariantUpdateService;
import pl.lilimi.catalog.admin.application.GarmentStockVersionConflictException;
import pl.lilimi.order.api.CreateOrderRequest;
import pl.lilimi.order.api.OrderContactRequest;
import pl.lilimi.order.api.OrderDeliveryRequest;
import pl.lilimi.order.api.OrderItemRequest;
import pl.lilimi.order.application.OrderSubmissionService;
import pl.lilimi.order.api.OrderAddressRequest;
import pl.lilimi.order.api.SweatshirtConfigurationRequest;
import pl.lilimi.order.application.OrderStockLimitException;
import pl.lilimi.order.application.OrderStockReservationService;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class OrderSubmissionConcurrencyTest {

  @Autowired
  private OrderSubmissionService submissionService;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private AdminGarmentVariantUpdateService variantUpdateService;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Autowired
  private OrderStockReservationService stockReservations;

  private record StockSnapshot(
    UUID variantId,
    UUID stockId,
    long variantVersion,
    long stockVersion,
    int quantity,
    int priceInGrosz,
    boolean active
  ) {
  }

  @Test
  void shouldCreateOnlyOneOrderForConcurrentSubmissions()
    throws Exception {

    var existingPackageIds = jdbcTemplate.queryForList(
      """
      SELECT id
      FROM digital_product_packages
      WHERE product_id = ?
        AND current_package = TRUE
      """,
      UUID.class,
      "pattern-001"
    );

    var packageId = DigitalPackageTestData.currentPackageId(
      jdbcTemplate,
      "pattern-001"
    );

    boolean packageCreatedByTest = existingPackageIds.isEmpty();

    var key = UUID.randomUUID();

    var request = new CreateOrderRequest(
      "pl",
      new OrderContactRequest(
        "Test Customer",
        "customer@example.com",
        null
      ),
      new OrderDeliveryRequest.Digital(),
      List.of(
        new OrderItemRequest.Digital("pattern-001", 1)
      )
    );

    long ordersBefore = count("orders");
    long itemsBefore = count("order_items");

    var ready = new CountDownLatch(2);
    var start = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(2);

    Callable<UUID> submit = () -> {
      ready.countDown();

      if (!start.await(10, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Start signal timed out");
      }

      return submissionService.submit(key, request).getId();
    };

    try {
      var first = executor.submit(submit);
      var second = executor.submit(submit);

      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();

      var firstId = first.get(30, TimeUnit.SECONDS);
      var secondId = second.get(30, TimeUnit.SECONDS);

      assertThat(secondId).isEqualTo(firstId);
      var confirmationCount = jdbcTemplate.queryForObject("""
      SELECT COUNT(*)
      FROM order_confirmation_emails
      WHERE order_id = ?
      """,
          Long.class,
          firstId
        );
      assertThat(confirmationCount).isEqualTo(1L);
      assertThat(count("orders")).isEqualTo(ordersBefore + 1);
      assertThat(count("order_items")).isEqualTo(itemsBefore + 1);

      var storedOrderId = jdbcTemplate.queryForObject("""
                SELECT order_id
                FROM order_submissions
                WHERE idempotency_key = ?
                """,
        UUID.class,
        key
      );

      assertThat(storedOrderId).isEqualTo(firstId);
    } finally {
      start.countDown();
      executor.shutdownNow();

      if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
        throw new IllegalStateException(
          "Submission threads did not terminate"
        );
      }

      cleanUp(key);

      if (packageCreatedByTest) {
        jdbcTemplate.update(
          "DELETE FROM digital_product_packages WHERE id = ?",
          packageId
        );
      }
    }
  }

  @Test
  void shouldReserveLastGarmentUnitOnlyOnceForConcurrentOrders() throws Exception {
    var variantId = jdbcTemplate.queryForObject("""
    SELECT id FROM garment_variants
    WHERE product_id = 'embroidered-002'
      AND pattern_id = 'pattern-001'
      AND fit = 'men' AND size = 'M' AND color = 'black'
      AND embroidery_option_id = 'large-back'
    """, UUID.class);
    var originalStock = jdbcTemplate.queryForObject(
      "SELECT quantity FROM garment_stock WHERE id = (SELECT stock_id FROM garment_variants WHERE id = ?)",
      Integer.class,
      variantId
    );

    var requests = List.of("large-back", "small-front").stream().map(option -> new CreateOrderRequest(
      "pl",
      new OrderContactRequest("Test Customer", "customer@example.com", null),
      new OrderDeliveryRequest.Courier(
        "dpd-courier",
        new OrderAddressRequest("Testowa 10", null, "65-001", "Zielona Góra", "PL")
      ),
      List.of(new OrderItemRequest.Sweatshirt(
        "embroidered-002",
        "pattern-001",
        new SweatshirtConfigurationRequest("men", "M", "black", option),
        1
      ))
    )).toList();

    var firstKey = UUID.randomUUID();
    var secondKey = UUID.randomUUID();
    var ready = new CountDownLatch(2);
    var start = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(2);

    try {
      jdbcTemplate.update("UPDATE garment_stock SET quantity = 1 WHERE id = (SELECT stock_id FROM garment_variants WHERE id = ?)", variantId);
      long ordersBefore = count("orders");

      var results = Map.of(firstKey, requests.get(0), secondKey, requests.get(1)).entrySet().stream()
        .map(entry -> executor.submit(() -> {
          ready.countDown();
          if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Start signal timed out");
          }

          try {
            submissionService.submit(entry.getKey(), entry.getValue());
            return true;
          } catch (OrderStockLimitException exception) {
            assertThat(exception.getVariantId()).isNotNull();
            assertThat(exception.getMaxQuantity()).isZero();
            return false;
          }
        }))
        .toList();

      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();

      assertThat(List.of(
        results.get(0).get(30, TimeUnit.SECONDS),
        results.get(1).get(30, TimeUnit.SECONDS)
      )).containsExactlyInAnyOrder(true, false);
      assertThat(count("orders")).isEqualTo(ordersBefore + 1);
      assertThat(jdbcTemplate.queryForObject(
        "SELECT quantity FROM garment_stock WHERE id = (SELECT stock_id FROM garment_variants WHERE id = ?)",
        Integer.class,
        variantId
      )).isZero();
    } finally {
      start.countDown();
      executor.shutdownNow();
      if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Submission threads did not terminate");
      }

      cleanUp(firstKey);
      cleanUp(secondKey);
      jdbcTemplate.update(
        "UPDATE garment_stock SET quantity = ? WHERE id = (SELECT stock_id FROM garment_variants WHERE id = ?)",
        originalStock,
        variantId
      );
    }
  }

  @Test
  void shouldRejectStaleAdminUpdateAfterConcurrentGarmentReservation() {
    var original = readStockSnapshot();
    var orderKey = UUID.randomUUID();

    try {
      jdbcTemplate.update("""
        UPDATE garment_stock
        SET quantity = 10
        WHERE id = ?
        """,
        original.stockId()
      );

      var displayed = readStockSnapshot();

      assertThat(displayed.quantity()).isEqualTo(10);

      assertStaleAdminUpdateRejected(
        displayed,
        () -> submissionService.submit(
          orderKey,
          garmentOrderRequest(3)
        )
      );

      var saved = readStockSnapshot();

      assertThat(saved.quantity()).isEqualTo(7);
      assertThat(saved.stockVersion())
        .isEqualTo(displayed.stockVersion() + 1);
      assertThat(saved.variantVersion())
        .isEqualTo(displayed.variantVersion());
      assertThat(saved.priceInGrosz())
        .isEqualTo(displayed.priceInGrosz());
      assertThat(saved.active()).isEqualTo(displayed.active());

    } finally {
      cleanUp(orderKey);

      jdbcTemplate.update("""
        UPDATE garment_stock
        SET quantity = ?, version = ?
        WHERE id = ?
        """,
        original.quantity(),
        original.stockVersion(),
        original.stockId()
      );
    }
  }

  @Test
  void shouldRejectStaleAdminUpdateAfterConcurrentReservationRelease() {
    var original = readStockSnapshot();
    var orderKey = UUID.randomUUID();

    try {
      jdbcTemplate.update("""
        UPDATE garment_stock
        SET quantity = 10
        WHERE id = ?
        """,
        original.stockId()
      );

      var order = submissionService.submit(
        orderKey,
        garmentOrderRequest(3)
      );

      var displayed = readStockSnapshot();

      assertThat(displayed.quantity()).isEqualTo(7);

      var orderId = order.getId();
      var cutoff = order.getCreatedAt().plusSeconds(3600);

      assertStaleAdminUpdateRejected(
        displayed,
        () -> stockReservations.processDueOrder(orderId, cutoff)
      );

      var saved = readStockSnapshot();

      assertThat(saved.quantity()).isEqualTo(10);
      assertThat(saved.stockVersion())
        .isEqualTo(displayed.stockVersion() + 1);
      assertThat(saved.variantVersion())
        .isEqualTo(displayed.variantVersion());
      assertThat(saved.priceInGrosz())
        .isEqualTo(displayed.priceInGrosz());
      assertThat(saved.active()).isEqualTo(displayed.active());

    } finally {
      cleanUp(orderKey);

      jdbcTemplate.update("""
        UPDATE garment_stock
        SET quantity = ?, version = ?
        WHERE id = ?
        """,
        original.quantity(),
        original.stockVersion(),
        original.stockId()
      );
    }
  }

  private void assertStaleAdminUpdateRejected(
    StockSnapshot displayed,
    Runnable concurrentOperation
  ) {
    var transaction = new TransactionTemplate(transactionManager);
    transaction.setTimeout(30);

    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      assertThatThrownBy(() ->
        transaction.executeWithoutResult(_ -> {
          var adminSnapshot = readStockSnapshot();

          assertThat(adminSnapshot).isEqualTo(displayed);

          CompletableFuture.runAsync(concurrentOperation, executor)
            .orTimeout(20, TimeUnit.SECONDS)
            .join();

          var request = new UpdateGarmentVariantRequest(
            adminSnapshot.priceInGrosz(),
            adminSnapshot.active(),
            adminSnapshot.quantity() + 5,
            adminSnapshot.variantVersion(),
            adminSnapshot.stockVersion(),
            null,
            null
          );

          variantUpdateService.updateVariant(
            "embroidered-002",
            adminSnapshot.variantId(),
            request
          );
        })
      ).isInstanceOf(GarmentStockVersionConflictException.class);
    }
  }

  private StockSnapshot readStockSnapshot() {
    return jdbcTemplate.queryForObject("""
      SELECT
        v.id AS variant_id,
        s.id AS stock_id,
        v.version AS variant_version,
        s.version AS stock_version,
        s.quantity,
        v.price_in_grosz,
        v.active
      FROM garment_variants v
      JOIN garment_stock s ON s.id = v.stock_id
      WHERE v.product_id = 'embroidered-002'
        AND v.pattern_id = 'pattern-001'
        AND v.fit = 'men'
        AND v.size = 'M'
        AND v.color = 'black'
        AND v.embroidery_option_id = 'large-back'
      """,
      (rs, _) -> new StockSnapshot(
        rs.getObject("variant_id", UUID.class),
        rs.getObject("stock_id", UUID.class),
        rs.getLong("variant_version"),
        rs.getLong("stock_version"),
        rs.getInt("quantity"),
        rs.getInt("price_in_grosz"),
        rs.getBoolean("active")
      )
    );
  }

  private CreateOrderRequest garmentOrderRequest(int quantity) {
    return new CreateOrderRequest(
      "pl",
      new OrderContactRequest(
        "Test Customer",
        "customer@example.com",
        null
      ),
      new OrderDeliveryRequest.Courier(
        "dpd-courier",
        new OrderAddressRequest(
          "Testowa 10",
          null,
          "65-001",
          "Zielona Góra",
          "PL"
        )
      ),
      List.of(new OrderItemRequest.Sweatshirt(
        "embroidered-002",
        "pattern-001",
        new SweatshirtConfigurationRequest(
          "men",
          "M",
          "black",
          "large-back"
        ),
        quantity
      ))
    );
  }

  private long count(String table) {
    return switch (table) {
      case "orders" -> jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM orders",
        Long.class
      );
      case "order_items" -> jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM order_items",
        Long.class
      );
      default -> throw new IllegalArgumentException(
        "Unsupported table"
      );
    };
  }

  private void cleanUp(UUID key) {
    var orderIds = jdbcTemplate.queryForList("""
            SELECT order_id
            FROM order_submissions
            WHERE idempotency_key = ?
              AND order_id IS NOT NULL
            """,
      UUID.class,
      key
    );

    jdbcTemplate.update("""
            DELETE FROM order_submissions
            WHERE idempotency_key = ?
            """,
      key
    );

    for (var orderId : orderIds) {
      jdbcTemplate.update(
        "DELETE FROM order_items WHERE order_id = ?",
        orderId
      );

      jdbcTemplate.update(
        "DELETE FROM orders WHERE id = ?",
        orderId
      );
    }
  }
}
