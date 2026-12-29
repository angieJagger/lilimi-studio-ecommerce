package pl.lilimi.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.application.LoginRateLimiter;
import pl.lilimi.auth.application.LoginReservation.AccountLimited;
import pl.lilimi.auth.application.LoginReservation.Admitted;
import pl.lilimi.auth.application.LoginReservation.SourceLimited;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;
import pl.lilimi.security.application.RequestRateLimiter.Accepted;
import pl.lilimi.security.turnstile.TurnstileRejectedException;
import pl.lilimi.security.turnstile.TurnstileUnavailableException;
import pl.lilimi.security.turnstile.TurnstileVerifier;

import java.util.stream.Stream;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class LoginRateLimitFilterTest {
  @Autowired MockMvc mvc;
  @MockitoBean LoginRateLimiter limiter;

  @MockitoBean TurnstileVerifier turnstile;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private PasswordEncoder passwords;

  @BeforeEach
  void resetLimiter() {
    reset(limiter);
  }

  @Test
  void shouldRejectExhaustedLoginBeforeCheckingPassword() throws Exception {
    when(limiter.reserveLogin("missing@example.com", "127.0.0.1"))
      .thenReturn(new SourceLimited(123));
    mvc.perform(post("/api/auth/login").with(csrf())
        .param("email", "missing@example.com").param("password", "anything"))
      .andExpect(status().isTooManyRequests())
      .andExpect(header().string("Retry-After", "123"))
      .andExpect(header().string("Cache-Control", "no-store"))
      .andExpect(jsonPath("$.code").value("LOGIN_RATE_LIMITED"));
    verify(limiter, times(1)).reserveLogin("missing@example.com", "127.0.0.1");
  }

  @Test
  void shouldKeepCsrfProtectionBeforeRateLimit() throws Exception {
    mvc.perform(post("/api/auth/login").param("email", "person@example.com"))
      .andExpect(status().isForbidden());
    verifyNoInteractions(limiter);
  }

  @Test
  void shouldKeepGenericAuthenticationFailureWhenAdmitted() throws Exception {
    var reservation = mock(Accepted.class);

    when(limiter.reserveLogin("missing@example.com", "127.0.0.1"))
      .thenReturn(new Admitted(reservation));

    mvc.perform(post("/api/auth/login").with(csrf())
        .param("email", "missing@example.com").param("password", "anything"))
      .andExpect(status().isUnauthorized());
    verify(limiter).reserveLogin("missing@example.com", "127.0.0.1");

    verify(reservation, never()).release();
  }

  @ParameterizedTest
  @MethodSource("reservationFailures")
  void shouldFailClosedWhenStorageIsUnavailable(
    RuntimeException failure
  ) throws Exception {

    when(limiter.reserveLogin(any(), any()))
      .thenThrow(failure);

    mvc.perform(loginRequest())
      .andExpect(status().isServiceUnavailable())
      .andExpect(header().string("Retry-After", "60"))
      .andExpect(header().string("Cache-Control", "no-store"))
      .andExpect(jsonPath("$.code").value("LOGIN_UNAVAILABLE"));

    verifyNoInteractions(turnstile);
  }

  @ParameterizedTest
  @MethodSource("reservationFailures")
  void shouldFailClosedWhenVerifiedReservationFails(
    RuntimeException failure
  ) throws Exception {

    exhaustAccountLimit(true);

    when(limiter.reserveVerifiedLogin("missing@example.com"))
      .thenThrow(failure);

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isServiceUnavailable())
      .andExpect(header().string("Retry-After", "60"))
      .andExpect(header().string("Cache-Control", "no-store"))
      .andExpect(jsonPath("$.code").value("LOGIN_UNAVAILABLE"));

    verify(turnstile).verify("token", "login");
  }

  @Test
  void shouldNotLimitBrowsingOrLogout() throws Exception {
    mvc.perform(get("/api/products")).andExpect(status().isOk());
    mvc.perform(post("/api/auth/logout").with(csrf())).andExpect(status().isNoContent());
    verifyNoInteractions(limiter);
  }

  @Test
  void shouldNotReadSpoofedForwardingHeaderInFilter() throws Exception {

    when(limiter.reserveLogin("missing@example.com", "127.0.0.1"))
      .thenReturn(new Admitted(mock(Accepted.class)));

    mvc.perform(post("/api/auth/login").with(csrf())
        .header("X-Forwarded-For", "203.0.113.45")
        .param("email", "missing@example.com").param("password", "anything"))
      .andExpect(status().isUnauthorized());
    verify(limiter).reserveLogin("missing@example.com", "127.0.0.1");
  }

  @ParameterizedTest
  @MethodSource("releaseFailures")
  void shouldPreserveSuccessfulAuthenticationWhenReleaseFails(
    RuntimeException failure
  ) throws Exception {

    String password = "Test-only-password-2026!";

    var account = accounts.saveAndFlush(new UserAccount(
      "release-failure@example.com",
      passwords.encode(password),
      UserRole.ADMIN
    ));

    try {
      var reservation = mock(Accepted.class);

      when(limiter.reserveLogin(account.getEmail(), "127.0.0.1"))
        .thenReturn(new Admitted(reservation));

      doThrow(failure).when(reservation).release();

      mvc.perform(post("/api/auth/login")
          .with(csrf())
          .param("email", account.getEmail())
          .param("password", password))
        .andExpect(status().isAccepted())
        .andExpect(header().string("Cache-Control", "no-store"));

      verify(reservation).release();
    } finally {
      accounts.deleteById(account.getId());
    }
  }

  @Test
  void shouldKeepAccountLimitWhenTurnstileIsDisabled() throws Exception {
    exhaustAccountLimit(false);

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isTooManyRequests())
      .andExpect(header().string("Retry-After", "123"))
      .andExpect(jsonPath("$.code").value("LOGIN_RATE_LIMITED"));

    verify(limiter, never()).reserveVerifiedLogin(any());
  }

  @Test
  void shouldRequireVerificationWhenAccountLimitIsExhausted() throws Exception {
    exhaustAccountLimit(true);

    mvc.perform(loginRequest())
      .andExpect(status().isForbidden())
      .andExpect(header().string("Cache-Control", "no-store"))
      .andExpect(jsonPath("$.code").value("LOGIN_VERIFICATION_REQUIRED"));

    verify(turnstile, never()).verify(any(), any());
    verify(limiter, never()).reserveVerifiedLogin(any());
  }

  @Test
  void shouldAllowExtraAttemptAfterVerification() throws Exception {
    exhaustAccountLimit(true);
    when(limiter.reserveVerifiedLogin("missing@example.com"))
      .thenReturn(new Admitted(mock(Accepted.class)));

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isUnauthorized());

    verify(turnstile).verify("token", "login");
    verify(limiter).reserveVerifiedLogin("missing@example.com");
  }

  @Test
  void shouldRejectWhenExtraAttemptsAreExhausted() throws Exception {
    exhaustAccountLimit(true);
    when(limiter.reserveVerifiedLogin("missing@example.com"))
      .thenReturn(new AccountLimited(45));

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isTooManyRequests())
      .andExpect(header().string("Retry-After", "45"))
      .andExpect(jsonPath("$.code").value("LOGIN_RATE_LIMITED"));
  }

  @Test
  void shouldNotUseExtraAttemptWhenTurnstileRejectsToken() throws Exception {
    exhaustAccountLimit(true);
    doThrow(new TurnstileRejectedException())
      .when(turnstile).verify("token", "login");

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code").value("TURNSTILE_REJECTED"));

    verify(limiter, never()).reserveVerifiedLogin(any());
  }

  @Test
  void shouldReportUnavailableTurnstile() throws Exception {
    exhaustAccountLimit(true);
    doThrow(new TurnstileUnavailableException())
      .when(turnstile).verify("token", "login");

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isServiceUnavailable())
      .andExpect(header().string("Retry-After", "30"))
      .andExpect(jsonPath("$.code").value("TURNSTILE_UNAVAILABLE"));

    verify(limiter, never()).reserveVerifiedLogin(any());
  }

  @Test
  void shouldNotBypassSourceLimitWithTurnstile() throws Exception {
    when(turnstile.isEnabled()).thenReturn(true);
    when(limiter.reserveLogin("missing@example.com", "127.0.0.1"))
      .thenReturn(new SourceLimited(123));

    mvc.perform(loginRequest().header("X-Turnstile-Token", "token"))
      .andExpect(status().isTooManyRequests())
      .andExpect(jsonPath("$.code").value("LOGIN_RATE_LIMITED"));

    verify(turnstile, never()).verify(any(), any());
    verify(limiter, never()).reserveVerifiedLogin(any());
  }

  private void exhaustAccountLimit(boolean turnstileEnabled) {
    when(turnstile.isEnabled()).thenReturn(turnstileEnabled);
    when(limiter.reserveLogin("missing@example.com", "127.0.0.1"))
      .thenReturn(new AccountLimited(123));
  }

  private MockHttpServletRequestBuilder loginRequest() {
    return post("/api/auth/login")
      .with(csrf())
      .param("email", "missing@example.com")
      .param("password", "anything");
  }

  private static Stream<RuntimeException> reservationFailures() {
    return Stream.of(
      new DataAccessResourceFailureException(
        "Test-only storage failure"
      ),
      new CannotCreateTransactionException(
        "Test-only transaction creation failure"
      ),
      new TransactionSystemException(
        "Test-only transaction failure"
      )
    );
  }

  private static Stream<RuntimeException> releaseFailures() {
    return Stream.of(
      new DataAccessResourceFailureException(
        "Test-only storage failure"
      ),
      new TransactionSystemException(
        "Test-only transaction failure"
      )
    );
  }
}
