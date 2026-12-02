package pl.lilimi.payment.stripe;

import java.util.UUID;

public record PaymentMethodLookupRequested(UUID paymentAttemptId) {
}
