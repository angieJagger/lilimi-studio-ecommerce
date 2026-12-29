package pl.lilimi.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.web.http.CookieSerializer.CookieValue;

import static org.assertj.core.api.Assertions.assertThat;

class SessionCookieConfigurationTest {

  private final SessionCookieConfiguration configuration =
    new SessionCookieConfiguration();

  @ParameterizedTest
  @CsvSource({
    "false, false, false",
    "false, true,  true",
    "true,  false, true",
    "true,  true,  true"
  })
  void shouldSecureSessionCookieWhenRequired(
    boolean forceSecure,
    boolean secureRequest,
    boolean expectedSecure
  ) {
    var serializer = configuration.sessionCookieSerializer(forceSecure);

    var request = new MockHttpServletRequest();
    request.setSecure(secureRequest);

    var response = new MockHttpServletResponse();

    serializer.writeCookieValue(
      new CookieValue(request, response, "test-session-id")
    );

    String cookie = response.getHeader(HttpHeaders.SET_COOKIE);

    assertThat(cookie).isNotNull();
    assertThat(cookie.contains("; Secure")).isEqualTo(expectedSecure);
  }

  @Test
  void shouldPreserveSessionCookieSecurityAttributes() {
    var serializer = configuration.sessionCookieSerializer(false);
    var request = new MockHttpServletRequest();
    var response = new MockHttpServletResponse();

    serializer.writeCookieValue(
      new CookieValue(request, response, "test-session-id")
    );

    String cookie = response.getHeader(HttpHeaders.SET_COOKIE);

    assertThat(cookie)
      .isNotNull()
      .startsWith("JSESSIONID=test-session-id;")
      .contains("Path=/")
      .contains("HttpOnly")
      .contains("SameSite=Lax")
      .doesNotContain("Domain=")
      .doesNotContain("Max-Age=")
      .doesNotContain("Expires=");
  }
}
