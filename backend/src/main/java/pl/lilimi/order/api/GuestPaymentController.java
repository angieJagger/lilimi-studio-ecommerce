package pl.lilimi.order.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.payment.access.GuestOrderAccessService;
import pl.lilimi.payment.status.OrderPaymentSummaryService;

import java.util.List;
import java.util.UUID;

@RestController
public class GuestPaymentController {
  private final GuestOrderAccessService access;
  private final OrderRepository orders;
  private final OrderPaymentSummaryService payments;

  public GuestPaymentController(
    GuestOrderAccessService access,
    OrderRepository orders,
    OrderPaymentSummaryService payments
  ) {
    this.access = access;
    this.orders = orders;
    this.payments = payments;
  }

  @GetMapping("/api/orders/{orderId}/guest-payment")
  @Transactional(readOnly = true)
  public ResponseEntity<CreateOrderResponse> getPayableOrder(
    @PathVariable UUID orderId,
    HttpServletRequest request
  ) {
    if (!access.hasAccess(request.getSession(false), orderId)) {
      return ResponseEntity.notFound().build();
    }

    return orders.findById(orderId)
      .filter(order -> order.getCustomerAccountId() == null)
      .filter(order -> !order.isReservationExpirationRequested())
      .filter(order -> payments.summarize(List.of(order)).get(orderId).canPay())
      .map(order -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(CreateOrderResponse.from(order, true)))
      .orElseGet(() -> ResponseEntity.notFound().build());
  }
}
