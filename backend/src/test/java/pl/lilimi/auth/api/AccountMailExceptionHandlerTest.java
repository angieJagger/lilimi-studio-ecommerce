package pl.lilimi.auth.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import pl.lilimi.auth.application.AccountMailSenderUnavailableException;
import pl.lilimi.auth.application.CustomerRegistrationService;
import pl.lilimi.auth.application.PasswordResetRequestService;
import pl.lilimi.auth.application.PasswordResetService;
import pl.lilimi.auth.application.ResendEmailVerificationService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AccountMailExceptionHandlerTest {

  private static final String EMAIL = "customer@example.com";

  private static final String ERROR_CODE =
    "EMAIL_DELIVERY_UNAVAILABLE";

  @Mock
  private CustomerRegistrationService registrationService;

  @Mock
  private PasswordResetRequestService resetRequestService;

  @Mock
  private PasswordResetService resetService;

  @Mock
  private ResendEmailVerificationService resendService;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.standaloneSetup(
        new CustomerRegistrationController(registrationService),
        new PasswordResetController(resetRequestService, resetService),
        new ResendEmailVerificationController(resendService)
      )
      .setControllerAdvice(new AccountMailExceptionHandler())
      .build();
  }

  @Test
  void shouldReturnServiceUnavailableWhenRegistrationMailFails()
    throws Exception {

    doThrow(new AccountMailSenderUnavailableException())
      .when(registrationService)
      .register(any(RegisterCustomerRequest.class));

    mockMvc.perform(post("/api/auth/register")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {
            "email": "customer@example.com",
            "password": "Test-password-2026!",
            "language": "pl"
          }
          """))
      .andExpect(status().isServiceUnavailable())
      .andExpect(status().reason(ERROR_CODE))
      .andExpect(content().string(""));
  }

  @Test
  void shouldReturnServiceUnavailableWhenPasswordResetMailFails()
    throws Exception {

    doThrow(new MailSendException("Internal SMTP failure"))
      .when(resetRequestService)
      .requestReset(EMAIL, "en");

    mockMvc.perform(post("/api/auth/request-password-reset")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {
            "email": "customer@example.com",
            "language": "en"
          }
          """))
      .andExpect(status().isServiceUnavailable())
      .andExpect(status().reason(ERROR_CODE))
      .andExpect(content().string(""));
  }

  @Test
  void shouldReturnServiceUnavailableWhenResendAuthenticationFails()
    throws Exception {

    doThrow(new MailAuthenticationException("SMTP authentication failed"))
      .when(resendService)
      .resend(EMAIL, "pl");

    mockMvc.perform(post("/api/auth/resend-verification")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {
            "email": "customer@example.com",
            "language": "pl"
          }
          """))
      .andExpect(status().isServiceUnavailable())
      .andExpect(status().reason(ERROR_CODE))
      .andExpect(content().string(""));
  }
}
