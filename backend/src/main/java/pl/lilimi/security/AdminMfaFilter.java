package pl.lilimi.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import pl.lilimi.auth.mfa.AdminMfaSession;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class AdminMfaFilter extends OncePerRequestFilter {

  private static final PathPatternRequestMatcher.Builder PATHS =
    PathPatternRequestMatcher.withDefaults();

  private static final RequestMatcher API =
    PATHS.matcher("/api/**");

  private static final RequestMatcher SESSION =
    PATHS.matcher(HttpMethod.GET, "/api/auth/session");

  private static final RequestMatcher ALLOWED_REQUESTS =
    new OrRequestMatcher(
      PATHS.matcher(HttpMethod.GET, "/api/auth/csrf"),
      PATHS.matcher(HttpMethod.GET, "/api/auth/mfa/status"),
      PATHS.matcher(HttpMethod.POST, "/api/auth/logout"),
      PATHS.matcher(HttpMethod.POST, "/api/auth/mfa/setup"),
      PATHS.matcher(HttpMethod.POST, "/api/auth/mfa/activate"),
      PATHS.matcher(HttpMethod.POST, "/api/auth/mfa/verify"),
      PATHS.matcher(HttpMethod.POST, "/api/auth/mfa/recovery")
    );

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain chain
  ) throws ServletException, IOException {

    var authentication = SecurityContextHolder.getContext()
      .getAuthentication();

    boolean admin = authentication != null
      && authentication.isAuthenticated()
      && authentication.getAuthorities().stream()
      .anyMatch(authority ->
        authority.getAuthority().equals("ROLE_ADMIN")
      );

    if (!admin || !API.matches(request)) {
      chain.doFilter(request, response);
      return;
    }

    if (ALLOWED_REQUESTS.matches(request)) {
      chain.doFilter(request, response);
      return;
    }

    if (AdminMfaSession.isVerifiedFor(
      request.getSession(false),
      authentication
    )) {
      chain.doFilter(request, response);
      return;
    }

    if (SESSION.matches(request)) {
      response.setStatus(HttpServletResponse.SC_NO_CONTENT);
      response.setHeader("Cache-Control", "no-store");
      response.setHeader("X-MFA-Required", "true");
      return;
    }

    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
    response.setContentType("application/json");
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setHeader("Cache-Control", "no-store");
    response.getWriter().write("""
      {"code":"MFA_REQUIRED"}
      """);
  }
}
