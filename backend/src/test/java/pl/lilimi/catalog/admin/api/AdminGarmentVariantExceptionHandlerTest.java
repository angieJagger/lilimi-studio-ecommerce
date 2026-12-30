package pl.lilimi.catalog.admin.api;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import pl.lilimi.catalog.GarmentStock;
import pl.lilimi.catalog.GarmentVariant;
import pl.lilimi.catalog.admin.application.GarmentStockVersionConflictException;
import pl.lilimi.catalog.admin.application.GarmentVariantVersionConflictException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AdminGarmentVariantExceptionHandlerTest {

  private final AdminGarmentVariantExceptionHandler handler =
    new AdminGarmentVariantExceptionHandler();

  @Test
  void shouldReturnStockConflictForExplicitStockVersionConflict() {
    var problem = handler.handleStockVersionConflict(
      new GarmentStockVersionConflictException()
    );

    assertConflict(problem, "GARMENT_STOCK_VERSION_CONFLICT");
  }

  @Test
  void shouldReturnVariantConflictForExplicitVariantVersionConflict() {
    var problem = handler.handleVersionConflict(
      new GarmentVariantVersionConflictException()
    );

    assertConflict(problem, "GARMENT_VARIANT_VERSION_CONFLICT");
  }

  @Test
  void shouldReturnStockConflictForOptimisticLockOnGarmentStock() {
    var exception = new ObjectOptimisticLockingFailureException(
      GarmentStock.class,
      UUID.randomUUID()
    );

    var problem = handler.handleVersionConflict(exception);

    assertConflict(problem, "GARMENT_STOCK_VERSION_CONFLICT");
  }

  @Test
  void shouldReturnStockConflictForOptimisticLockWithStockClassName() {
    var exception = new ObjectOptimisticLockingFailureException(
      GarmentStock.class.getName(),
      UUID.randomUUID()
    );

    var problem = handler.handleVersionConflict(exception);

    assertConflict(problem, "GARMENT_STOCK_VERSION_CONFLICT");
  }

  @Test
  void shouldReturnVariantConflictForOptimisticLockOnGarmentVariant() {
    var exception = new ObjectOptimisticLockingFailureException(
      GarmentVariant.class,
      UUID.randomUUID()
    );

    var problem = handler.handleVersionConflict(exception);

    assertConflict(problem, "GARMENT_VARIANT_VERSION_CONFLICT");
  }

  @Test
  void shouldPreserveFallbackForUnspecifiedOptimisticLockConflict() {
    var exception = new OptimisticLockingFailureException(
      "Concurrent update detected"
    );

    var problem = handler.handleVersionConflict(exception);

    assertConflict(problem, "GARMENT_VARIANT_VERSION_CONFLICT");
  }

  private static void assertConflict(
    ProblemDetail problem,
    String expectedCode
  ) {
    assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    assertThat(problem.getProperties())
      .isNotNull()
      .containsEntry("code", expectedCode);
  }
}
