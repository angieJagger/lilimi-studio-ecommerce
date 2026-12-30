package pl.lilimi.catalog;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.catalog.admin.api.AdminGarmentVariantExceptionHandler;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class GarmentStockConcurrencyTest {

  @Autowired
  private EntityManager entityManager;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Autowired
  private AdminGarmentVariantExceptionHandler exceptionHandler;

  private enum UpdateResult {
    UPDATED,
    CONFLICT
  }

  @Test
  void shouldRejectOneOfTwoConcurrentStockUpdates()
    throws Exception {
    UUID stockId = createStock(10);

    try {
      var barrier = new CyclicBarrier(2);

      try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
        var first = executor.submit(
          () -> updateStock(stockId, 15, barrier)
        );

        var second = executor.submit(
          () -> updateStock(stockId, 7, barrier)
        );

        var firstResult = first.get(20, TimeUnit.SECONDS);
        var secondResult = second.get(20, TimeUnit.SECONDS);

        assertThat(List.of(firstResult, secondResult))
          .containsExactlyInAnyOrder(
            UpdateResult.UPDATED,
            UpdateResult.CONFLICT
          );

        int expectedQuantity =
          firstResult == UpdateResult.UPDATED ? 15 : 7;

        assertThat(quantity(stockId)).isEqualTo(expectedQuantity);
        assertThat(version(stockId)).isEqualTo(1L);
      }
    } finally {
      deleteStock(stockId);
    }
  }

  @Test
  void shouldAllowConcurrentUpdatesOfIndependentStockRecords()
    throws Exception {
    UUID firstStockId = createStock(10);

    try {
      UUID secondStockId = createStock(20);

      try {
        var barrier = new CyclicBarrier(2);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
          var first = executor.submit(
            () -> updateStock(firstStockId, 15, barrier)
          );

          var second = executor.submit(
            () -> updateStock(secondStockId, 17, barrier)
          );

          var firstResult = first.get(20, TimeUnit.SECONDS);
          var secondResult = second.get(20, TimeUnit.SECONDS);

          assertThat(List.of(firstResult, secondResult))
            .containsOnly(UpdateResult.UPDATED);

          assertThat(quantity(firstStockId)).isEqualTo(15);
          assertThat(quantity(secondStockId)).isEqualTo(17);

          assertThat(version(firstStockId)).isEqualTo(1L);
          assertThat(version(secondStockId)).isEqualTo(1L);
        }
      } finally {
        deleteStock(secondStockId);
      }
    } finally {
      deleteStock(firstStockId);
    }
  }

  private UpdateResult updateStock(
    UUID stockId,
    int quantity,
    CyclicBarrier barrier
  ) {
    var transaction = new TransactionTemplate(transactionManager);
    transaction.setTimeout(15);

    try {
      transaction.executeWithoutResult(_ -> {
        var stock = entityManager.find(GarmentStock.class, stockId);

        assertThat(stock).isNotNull();
        assertThat(stock.getVersion()).isZero();

        awaitBothTransactions(barrier);

        stock.setAvailableQuantity(quantity);
      });

      return UpdateResult.UPDATED;
    } catch (OptimisticLockingFailureException exception) {
      assertStockConflict(exception);
      return UpdateResult.CONFLICT;
    }
  }

  private void assertStockConflict(
    OptimisticLockingFailureException exception
  ) {
    assertThat(exception).isInstanceOfSatisfying(
      ObjectOptimisticLockingFailureException.class,
      failure -> assertThat(failure.getPersistentClassName())
        .isEqualTo(GarmentStock.class.getName())
    );

    var problem = exceptionHandler.handleVersionConflict(exception);

    assertThat(problem.getStatus())
      .isEqualTo(HttpStatus.CONFLICT.value());

    assertThat(problem.getProperties())
      .isNotNull()
      .containsEntry("code", "GARMENT_STOCK_VERSION_CONFLICT");
  }

  private static void awaitBothTransactions(CyclicBarrier barrier) {
    try {
      barrier.await(10, TimeUnit.SECONDS);
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(
        "Concurrent stock update interrupted",
        exception
      );
    } catch (BrokenBarrierException | TimeoutException exception) {
      throw new IllegalStateException(
        "Both transactions failed to reach the barrier",
        exception
      );
    }
  }

  private UUID createStock(int quantity) {
    UUID id = UUID.randomUUID();

    jdbc.update("""
        INSERT INTO garment_stock (
          id, product_id, fit, size, color, quantity
        )
        VALUES (?, 'embroidered-002', 'regular', 'M', ?, ?)
        """,
      id,
      id.toString().replace("-", "").substring(0, 16),
      quantity
    );

    return id;
  }

  private void deleteStock(UUID stockId) {
    jdbc.update(
      "DELETE FROM garment_stock WHERE id = ?",
      stockId
    );
  }

  private Integer quantity(UUID stockId) {
    return jdbc.queryForObject(
      "SELECT quantity FROM garment_stock WHERE id = ?",
      Integer.class,
      stockId
    );
  }

  private Long version(UUID stockId) {
    return jdbc.queryForObject(
      "SELECT version FROM garment_stock WHERE id = ?",
      Long.class,
      stockId
    );
  }
}
