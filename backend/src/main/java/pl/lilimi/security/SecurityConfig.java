package pl.lilimi.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.transaction.TransactionException;

import pl.lilimi.auth.persistence.UserAccountRepository;
import pl.lilimi.auth.application.LoginRateLimiter;
import pl.lilimi.auth.mfa.AdminMfaSession;
import pl.lilimi.security.application.PublicFormRateLimiter;
import pl.lilimi.security.turnstile.TurnstileFilter;
import pl.lilimi.security.turnstile.TurnstileVerifier;

import static pl.lilimi.security.SessionCookieConfiguration.SESSION_COOKIE_NAME;

@Configuration
@EnableWebSecurity
@ConditionalOnWebApplication(
  type = ConditionalOnWebApplication.Type.SERVLET
)
public class SecurityConfig {

  private static final Logger log =
    LoggerFactory.getLogger(SecurityConfig.class);

  static AuthorizationManager<RequestAuthorizationContext>
  verifiedAdminAccess() {
    AuthorizationManager<RequestAuthorizationContext> verifiedMfa =
      (authentication, context) -> new AuthorizationDecision(
        AdminMfaSession.isVerifiedFor(
          context.getRequest().getSession(false),
          authentication.get()
        )
      );

    return AuthorizationManagers.allOf(
      AuthorityAuthorizationManager.hasRole("ADMIN"),
      verifiedMfa
    );
  }

  @Bean
  public SecurityFilterChain securityFilterChain(
    HttpSecurity http,
    UserAccountRepository accounts,
    LoginRateLimiter loginRateLimiter,
    PublicFormRateLimiter publicFormRateLimiter,
    Environment environment,
    TurnstileVerifier turnstileVerifier
  ) throws Exception {

    http
      .addFilterBefore(new LoginRateLimitFilter(loginRateLimiter, turnstileVerifier),
        UsernamePasswordAuthenticationFilter.class)
      .addFilterAfter(
        new TurnstileFilter(turnstileVerifier),
        CsrfFilter.class
      )
      .addFilterBefore(
        new PublicFormRateLimitFilter(publicFormRateLimiter),
        CsrfFilter.class
      )
      .addFilterAfter(
        new CredentialsVersionFilter(accounts),
        SecurityContextHolderFilter.class
      )
      .addFilterAfter(
        new AdminMfaFilter(),
        CredentialsVersionFilter.class
      )
      .authorizeHttpRequests(authorize -> {
        authorize
          .dispatcherTypeMatchers(DispatcherType.ERROR)
          .permitAll();

        if (environment.acceptsProfiles(Profiles.of("local"))) {
          authorize.requestMatchers(
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/v3/api-docs.yaml"
          ).permitAll();
        }

        authorize

        .requestMatchers(
          HttpMethod.GET,
          "/api/products",
          "/api/products/**",
          "/actuator/health",
          "/api/auth/csrf",
          "/api/auth/session",
          "/api/security/turnstile",
          "/api/shop/configuration",
          "/api/payments/attempts/*",
          "/api/orders/*/items/*/download",
          "/api/orders/*/downloads",
          "/api/orders/*/guest-payment",
          "/api/digital-downloads",
          "/api/digital-downloads/items/*/download"
        ).permitAll()
        .requestMatchers(
          HttpMethod.POST,
          "/api/orders",
          "/api/orders/*/payment-session",
          "/api/orders/*/payment-session/resume",
          "/api/digital-downloads/resend",
          "/api/payments/stripe/webhook",
          "/api/project-inquiries",
          "/api/auth/register",
          "/api/auth/verify-email",
          "/api/auth/resend-verification",
          "/api/auth/request-password-reset",
          "/api/auth/reset-password"
        ).permitAll()
        .requestMatchers(
          HttpMethod.GET,
          "/api/auth/me"
        ).authenticated()
        .requestMatchers(
          HttpMethod.GET,
          "/api/account/orders",
          "/api/account/orders/**"
        ).authenticated()
        .requestMatchers(
          HttpMethod.GET,
          "/api/account/profile"
        ).hasRole("CUSTOMER")
        .requestMatchers(
          HttpMethod.PUT,
          "/api/account/profile"
        ).hasRole("CUSTOMER")
          .requestMatchers("/api/auth/mfa/**").hasRole("ADMIN")
          .requestMatchers("/api/admin/**").access(verifiedAdminAccess())
          .anyRequest().denyAll();
      })
      .csrf(csrf -> csrf
        .spa()
        .csrfTokenRepository(csrfTokenRepository())
        .ignoringRequestMatchers(
          PathPatternRequestMatcher.withDefaults().matcher(
            HttpMethod.POST,
            "/api/payments/stripe/webhook"
          )
        )
      )
      .sessionManagement(session -> session
        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
      )
      .requestCache(cache -> cache.disable())
      .httpBasic(AbstractHttpConfigurer::disable)
      .formLogin(form -> form
        .loginPage("/api/auth/login")
        .loginProcessingUrl("/api/auth/login")
        .usernameParameter("email")
        .passwordParameter("password")
        .successHandler((request, response, authentication) -> {
          AdminMfaSession.clear(request.getSession(false));
          releaseLoginReservation(request);
          response.setHeader("Cache-Control", "no-store");

          boolean admin = authentication.getAuthorities().stream()
            .anyMatch(authority ->
              authority.getAuthority().equals("ROLE_ADMIN")
            );

          response.setStatus(admin ? 202 : 204);
        })
        .failureHandler((request, response, exception) ->
          response.setStatus(401)
        )
        .permitAll()
      )
      .logout(logout -> logout
        .logoutUrl("/api/auth/logout")
        .invalidateHttpSession(true)
        .clearAuthentication(true)
        .deleteCookies(SESSION_COOKIE_NAME)
        .logoutSuccessHandler((request, response, authentication) ->
          response.setStatus(204)
        )
        .permitAll()
      )
      .exceptionHandling(exceptions -> exceptions
        .authenticationEntryPoint((request, response, exception) ->
          response.setStatus(401)
        )
        .accessDeniedHandler((request, response, exception) ->
          response.setStatus(403)
        )
      );
    return http.build();
  }

  private static CookieCsrfTokenRepository csrfTokenRepository() {
    var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();

    repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));

    return repository;
  }

  private static void releaseLoginReservation(
    HttpServletRequest request
  ) {
    try {
      LoginRateLimitFilter.releaseAccountReservation(request);
    } catch (DataAccessException | TransactionException exception) {
      log.warn(
        "Failed to release account rate limit reservation after successful authentication",
        exception
      );
    }
  }
}
