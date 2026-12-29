package pl.lilimi.payment.stripe;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.param.PaymentIntentRetrieveParams;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.domain.PaymentAttemptStatus;

@Component
@ConditionalOnProperty(
  prefix = "lilimi.payments.stripe",
  name = "enabled",
  havingValue = "true"
)
@Transactional(propagation = Propagation.NEVER)
public class StripePaymentMethodGateway {

  private final StripeClient client;

  public StripePaymentMethodGateway(StripeClient client) {
    this.client = client;
  }

  public String fetch(PaymentAttempt attempt)
    throws StripeException {

    if (attempt.getStatus() != PaymentAttemptStatus.SUCCEEDED
      || attempt.getStripePaymentIntentId() == null) {
      throw new IllegalArgumentException(
        "A confirmed payment is required"
      );
    }

    var params = PaymentIntentRetrieveParams.builder()
      .addExpand("latest_charge")
      .build();

    var intent = client.v1().paymentIntents().retrieve(
      attempt.getStripePaymentIntentId(),
      params
    );

    if (!attempt.getStripePaymentIntentId().equals(intent.getId())
      || !Boolean.valueOf(attempt.isLivemode())
      .equals(intent.getLivemode())
      || !"succeeded".equals(intent.getStatus())
      || !Long.valueOf(attempt.getAmountInGrosz())
      .equals(intent.getAmountReceived())
      || !attempt.getCurrency()
      .equalsIgnoreCase(intent.getCurrency())) {
      throw new IllegalStateException(
        "Stripe payment does not match the saved attempt"
      );
    }

    var charge = intent.getLatestChargeObject();

    if (charge == null
      || !Boolean.TRUE.equals(charge.getPaid())
      || !attempt.getStripePaymentIntentId()
      .equals(charge.getPaymentIntent())
      || charge.getPaymentMethodDetails() == null) {
      throw new IllegalStateException(
        "Successful charge details are unavailable"
      );
    }

    String type = charge.getPaymentMethodDetails().getType();

    if (type == null
      || type.isBlank()
      || type.length() > 64
      || !type.equals(type.strip())) {
      throw new IllegalStateException(
        "Stripe payment method type is unavailable"
      );
    }

    return type;
  }
}
