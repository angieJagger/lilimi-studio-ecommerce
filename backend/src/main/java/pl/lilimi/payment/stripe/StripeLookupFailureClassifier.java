package pl.lilimi.payment.stripe;

import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.RateLimitException;
import com.stripe.exception.StripeException;

final class StripeLookupFailureClassifier {

  private StripeLookupFailureClassifier() {
  }

  static boolean isPermanent(Exception exception) {
    return switch (exception) {
      case ApiConnectionException _ -> false;
      case RateLimitException _ -> false;
      case StripeException stripeException ->
        isPermanentStatus(stripeException.getStatusCode());
      default -> false;
    };
  }

  private static boolean isPermanentStatus(Integer statusCode) {
    return switch (statusCode) {
      case 400, 401, 403, 404 -> true;
      case null, default -> false;
    };
  }
}
