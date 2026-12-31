package pl.lilimi.catalog.admin.api;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pl.lilimi.catalog.GarmentStock;
import pl.lilimi.catalog.admin.application.GarmentStockVersionConflictException;
import pl.lilimi.catalog.admin.application.GarmentVariantVersionConflictException;

@RestControllerAdvice(
  assignableTypes = AdminGarmentVariantController.class
)
public class AdminGarmentVariantExceptionHandler {

  private static final String STOCK_CONFLICT_CODE =
    "GARMENT_STOCK_VERSION_CONFLICT";

  private static final String VARIANT_CONFLICT_CODE =
    "GARMENT_VARIANT_VERSION_CONFLICT";

  private static final String STOCK_CONFLICT_DETAIL =
    "Shared stock was modified. Reload variants before updating.";

  private static final String VARIANT_CONFLICT_DETAIL =
    "Variant was modified. Reload variants before updating.";

  @ExceptionHandler(GarmentStockVersionConflictException.class)
  public ProblemDetail handleStockVersionConflict(
    GarmentStockVersionConflictException exception
  ) {
    return conflict(STOCK_CONFLICT_CODE, STOCK_CONFLICT_DETAIL);
  }

  @ExceptionHandler({
    GarmentVariantVersionConflictException.class,
    OptimisticLockingFailureException.class
  })
  public ProblemDetail handleVersionConflict(Exception exception) {
    if (isStockConflict(exception)) {
      return conflict(STOCK_CONFLICT_CODE, STOCK_CONFLICT_DETAIL);
    }

    return conflict(VARIANT_CONFLICT_CODE, VARIANT_CONFLICT_DETAIL);
  }

  private static boolean isStockConflict(Exception exception) {
    return exception instanceof ObjectOptimisticLockingFailureException failure
      && GarmentStock.class.getName().equals(failure.getPersistentClassName());
  }

  private static ProblemDetail conflict(String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(
      HttpStatus.CONFLICT,
      detail
    );

    problem.setProperty("code", code);

    return problem;
  }
}
