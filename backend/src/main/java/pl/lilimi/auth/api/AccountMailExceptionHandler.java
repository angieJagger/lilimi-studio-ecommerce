package pl.lilimi.auth.api;

import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import pl.lilimi.auth.application.AccountMailSenderUnavailableException;

@RestControllerAdvice(assignableTypes = {
  CustomerRegistrationController.class,
  PasswordResetController.class,
  ResendEmailVerificationController.class
})
public class AccountMailExceptionHandler {

  @ExceptionHandler({
    AccountMailSenderUnavailableException.class,
    MailException.class
  })
  @ResponseStatus(
    value = HttpStatus.SERVICE_UNAVAILABLE,
    reason = "EMAIL_DELIVERY_UNAVAILABLE"
  )
  public void handleMailDeliveryFailure() {
    // The response status and reason are defined by @ResponseStatus.
  }
}
