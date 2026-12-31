package pl.lilimi.order.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.ResponseEntity;

import pl.lilimi.order.application.InvalidOrderDeliveryException;
import pl.lilimi.order.application.OrderPriceChangedException;
import pl.lilimi.order.application.OrderProductUnavailableException;
import pl.lilimi.order.application.OrderProductQuantityLimitException;
import pl.lilimi.order.application.OrderSubmissionConflictException;
import pl.lilimi.order.application.OrderStockLimitException;
import pl.lilimi.order.application.OrderRateLimitExceededException;
import pl.lilimi.order.application.OrderTotalQuantityLimitException;
import pl.lilimi.security.turnstile.TurnstileRejectedException;
import pl.lilimi.security.turnstile.TurnstileUnavailableException;

@RestControllerAdvice(assignableTypes = OrderController.class)
public class OrderExceptionHandler {

  @ExceptionHandler(OrderProductUnavailableException.class)
  public ProblemDetail handleUnavailableProduct(
    OrderProductUnavailableException exception
  ) {
    var problem = problem(
      HttpStatus.CONFLICT,
      "Product unavailable",
      "A product or selected variant is no longer available.",
      "ORDER_PRODUCT_UNAVAILABLE"
    );

    problem.setProperty("productId", exception.getProductId());

    return problem;
  }

  @ExceptionHandler(OrderStockLimitException.class)
  public ProblemDetail handleStockLimit(OrderStockLimitException exception) {
    var problem = problem(
      HttpStatus.CONFLICT,
      "Requested quantity exceeds available stock",
      "Reduce the quantity and try again.",
      "ORDER_STOCK_LIMIT"
    );
    problem.setProperty("productId", exception.getProductId());
    problem.setProperty("maxQuantity", exception.getMaxQuantity());
    if (exception.getVariantId() != null) {
      problem.setProperty("variantId", exception.getVariantId());
    }
    return problem;
  }

  @ExceptionHandler(OrderProductQuantityLimitException.class)
  public ProblemDetail handleProductQuantityLimit(
    OrderProductQuantityLimitException exception
  ) {
    var problem = problem(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Product quantity limit exceeded",
      "Reduce the total quantity of this product in the order.",
      "ORDER_PRODUCT_QUANTITY_LIMIT"
    );

    problem.setProperty("productId", exception.getProductId());
    problem.setProperty("maxQuantity", exception.getMaxQuantity());
    problem.setProperty("requestedQuantity", exception.getRequestedQuantity());

    return problem;
  }

  @ExceptionHandler(OrderTotalQuantityLimitException.class)
  public ProblemDetail handleTotalQuantityLimit(
    OrderTotalQuantityLimitException exception
  ) {
    var problem = problem(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Total order quantity limit exceeded",
      "Reduce the total quantity of items in the order.",
      "ORDER_TOTAL_QUANTITY_LIMIT"
    );

    problem.setProperty("maxQuantity", exception.getMaxQuantity());
    problem.setProperty("requestedQuantity", exception.getRequestedQuantity());

    return problem;
  }

  @ExceptionHandler(InvalidOrderDeliveryException.class)
  public ProblemDetail handleInvalidDelivery(
    InvalidOrderDeliveryException exception
  ) {
    return problem(
      HttpStatus.BAD_REQUEST,
      "Invalid delivery",
      "The delivery method does not match the order.",
      "ORDER_DELIVERY_INVALID"
    );
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ProblemDetail handleValidation(
    MethodArgumentNotValidException exception
  ) {
    var problem = problem(
      HttpStatus.BAD_REQUEST,
      "Invalid order data",
      "One or more order fields are invalid.",
      "ORDER_VALIDATION_FAILED"
    );

    var fields = exception.getBindingResult()
      .getFieldErrors()
      .stream()
      .map(error -> error.getField())
      .distinct()
      .sorted()
      .toList();

    problem.setProperty("fields", fields);

    return problem;
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ProblemDetail handleUnreadableRequest(
    HttpMessageNotReadableException exception
  ) {
    return problem(
      HttpStatus.BAD_REQUEST,
      "Invalid request body",
      "The request contains malformed JSON or an unsupported value.",
      "ORDER_REQUEST_INVALID"
    );
  }

  @ExceptionHandler(OrderPriceChangedException.class)
  public ProblemDetail handlePriceChange(OrderPriceChangedException exception) {
    var problem = problem(
      HttpStatus.CONFLICT,
      "Order total changed",
      "Review the updated total before submitting the order again.",
      "ORDER_PRICE_CHANGED"
    );
    problem.setProperty("totalInGrosz", exception.getTotalInGrosz());
    return problem;
  }

  @ExceptionHandler(OrderSubmissionConflictException.class)
  public ProblemDetail handleSubmissionConflict(
    OrderSubmissionConflictException exception
  ) {
    return problem(
      HttpStatus.CONFLICT,
      "Order submission conflict",
      "The idempotency key was already used for different order data.",
      "ORDER_SUBMISSION_CONFLICT"
    );
  }

  @ExceptionHandler(OrderRateLimitExceededException.class)
  public ResponseEntity<ProblemDetail> handleRateLimit(
    OrderRateLimitExceededException exception
  ) {
    var body = problem(
      HttpStatus.TOO_MANY_REQUESTS,
      "Order creation rate limit exceeded",
      "Too many orders have been created from this source. Try again later.",
      "ORDER_RATE_LIMITED"
    );

    return ResponseEntity
      .status(HttpStatus.TOO_MANY_REQUESTS)
      .header(
        "Retry-After",
        Long.toString(exception.getRetryAfterSeconds())
      )
      .header("Cache-Control", "no-store")
      .body(body);
  }

  @ExceptionHandler(TurnstileRejectedException.class)
  public ProblemDetail handleTurnstileRejected() {
    return problem(
      HttpStatus.FORBIDDEN,
      "Verification rejected",
      "Verify again before submitting the order.",
      "TURNSTILE_REJECTED"
    );
  }

  @ExceptionHandler(TurnstileUnavailableException.class)
  public ResponseEntity<ProblemDetail> handleTurnstileUnavailable() {
    var body = problem(
      HttpStatus.SERVICE_UNAVAILABLE,
      "Verification unavailable",
      "Try submitting the order again later.",
      "TURNSTILE_UNAVAILABLE"
    );

    return ResponseEntity
      .status(HttpStatus.SERVICE_UNAVAILABLE)
      .header("Retry-After", "30")
      .header("Cache-Control", "no-store")
      .body(body);
  }

  private ProblemDetail problem(
    HttpStatus status,
    String title,
    String detail,
    String code
  ) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    problem.setProperty("code", code);
    return problem;
  }
}
