package pl.lilimi.order;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import pl.lilimi.order.api.GuestPaymentController;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.domain.OrderStatus;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.order.persistence.OrderSubmissionRepository;
import pl.lilimi.payment.access.GuestOrderAccessService;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;
import pl.lilimi.payment.status.OrderPaymentSummaryService;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GuestPaymentControllerTest {
  private final UUID orderId = UUID.randomUUID();
  private final OrderRepository orders = mock(OrderRepository.class);
  private final OrderSubmissionRepository submissions = mock(OrderSubmissionRepository.class);
  private final GuestOrderAccessService access = new GuestOrderAccessService(submissions);
  private final PaymentAttemptRepository attempts = mock(PaymentAttemptRepository.class);
  private final GuestPaymentController controller = new GuestPaymentController(
    access, orders, new OrderPaymentSummaryService(attempts, true)
  );
  private final MockHttpServletRequest request = new MockHttpServletRequest();

  @Test
  void shouldRequireTheOriginalGuestSessionBeforeLookingUpOrder() {
    assertThat(controller.getPayableOrder(orderId, request).getStatusCode())
      .isEqualTo(HttpStatus.NOT_FOUND);
    verifyNoInteractions(orders, attempts);
  }

  @Test
  void shouldOnlyExposePayableGuestOrdersAndPreventCaching() {
    var owner = access.submissionOwner(request.getSession());
    when(submissions.belongsToGuest(orderId, owner)).thenReturn(true);
    var order = mock(Order.class);
    when(order.getId()).thenReturn(orderId);
    when(order.getStatus()).thenReturn(OrderStatus.NEW);
    when(order.getTotalInGrosz()).thenReturn(2900L);
    when(orders.findById(orderId)).thenReturn(Optional.of(order));

    var response = controller.getPayableOrder(orderId, request);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getCacheControl()).contains("no-store");
    assertThat(response.getBody().totalInGrosz()).isEqualTo(2900L);

    when(order.isReservationExpirationRequested()).thenReturn(true);
    assertThat(controller.getPayableOrder(orderId, request).getStatusCode())
      .isEqualTo(HttpStatus.NOT_FOUND);
    when(order.isReservationExpirationRequested()).thenReturn(false);
    when(order.getCustomerAccountId()).thenReturn(UUID.randomUUID());
    assertThat(controller.getPayableOrder(orderId, request).getStatusCode())
      .isEqualTo(HttpStatus.NOT_FOUND);
  }
}
