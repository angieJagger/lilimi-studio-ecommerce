package pl.lilimi.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import pl.lilimi.auth.application.LoginRateLimiter;
import pl.lilimi.auth.application.LoginReservation;
import pl.lilimi.security.application.RequestRateLimiter.Accepted;
import pl.lilimi.security.turnstile.TurnstileRejectedException;
import pl.lilimi.security.turnstile.TurnstileUnavailableException;
import pl.lilimi.security.turnstile.TurnstileVerifier;

import java.io.IOException;

public class LoginRateLimitFilter extends OncePerRequestFilter {

  private static final String ACCOUNT_RESERVATION =
    LoginRateLimitFilter.class.getName() + ".accountReservation";

  private static final String TURNSTILE_ACTION = "login";

  private final LoginRateLimiter limiter;
  private final TurnstileVerifier turnstile;
  private final PathPatternRequestMatcher login = PathPatternRequestMatcher.withDefaults()
    .matcher(HttpMethod.POST, "/api/auth/login");

  public LoginRateLimitFilter(
    LoginRateLimiter limiter,
    TurnstileVerifier turnstile
  ) {
    this.limiter = limiter;
    this.turnstile = turnstile;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !login.matches(request);
  }

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain chain
  ) throws ServletException, IOException {

    String email = request.getParameter("email");
    LoginReservation reservation;

    try {
      // The gateway must overwrite forwarding headers.
      // Never parse client-supplied X-Forwarded-For here.
      reservation = limiter.reserveLogin(email, request.getRemoteAddr());

      if (
        reservation instanceof LoginReservation.AccountLimited
          && turnstile.isEnabled()
      ) {
        String token = request.getHeader("X-Turnstile-Token");

        if (token == null || token.isBlank()) {
          reject(response, 403, "LOGIN_VERIFICATION_REQUIRED");
          return;
        }

        // Verify first, so invalid tokens cannot use up the extra attempts.
        turnstile.verify(token, TURNSTILE_ACTION);
        reservation = limiter.reserveVerifiedLogin(email);
      }
    } catch (TurnstileRejectedException exception) {
      reject(response, 403, "TURNSTILE_REJECTED");
      return;
    } catch (TurnstileUnavailableException exception) {
      logger.warn("Turnstile is unavailable during login verification");
      reject(response, 503, 30, "TURNSTILE_UNAVAILABLE");
      return;
    } catch (DataAccessException | TransactionException exception) {
      logger.error("Login rate limit storage is unavailable");
      reject(response, 503, 60, "LOGIN_UNAVAILABLE");
      return;
    }

    switch (reservation) {
      case LoginReservation.SourceLimited(var retryAfterSeconds) ->
        reject(response, 429, retryAfterSeconds, "LOGIN_RATE_LIMITED");

      case LoginReservation.AccountLimited(var retryAfterSeconds) ->
        reject(response, 429, retryAfterSeconds, "LOGIN_RATE_LIMITED");

      case LoginReservation.Admitted(var accepted) -> {
        request.setAttribute(ACCOUNT_RESERVATION, accepted);
        chain.doFilter(request, response);
      }
    }
  }

  static void releaseAccountReservation(HttpServletRequest request) {
    if (request.getAttribute(ACCOUNT_RESERVATION)
      instanceof Accepted reservation) {
      request.removeAttribute(ACCOUNT_RESERVATION);
      reservation.release();
    }
  }

  private void reject(
    HttpServletResponse response,
    int status,
    long retryAfter,
    String code
  ) throws IOException {
    response.setHeader("Retry-After", Long.toString(retryAfter));
    reject(response, status, code);
  }

  private void reject(
    HttpServletResponse response,
    int status,
    String code
  ) throws IOException {
    response.setStatus(status);
    response.setHeader("Cache-Control", "no-store");
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.getWriter().write("{\"code\":\"" + code + "\"}");
  }
}
