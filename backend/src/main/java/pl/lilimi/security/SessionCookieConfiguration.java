package pl.lilimi.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration(proxyBeanMethods = false)
public class SessionCookieConfiguration {

  static final String SESSION_COOKIE_NAME = "JSESSIONID";

  @Bean
  CookieSerializer sessionCookieSerializer(
    @Value("${server.servlet.session.cookie.secure:false}") boolean forceSecure
  ) {
    var serializer = new DefaultCookieSerializer();
    serializer.setCookieName(SESSION_COOKIE_NAME);
    serializer.setUseBase64Encoding(false);
    serializer.setCookiePath("/");
    serializer.setUseHttpOnlyCookie(true);
    serializer.setSameSite("Lax");
    if (forceSecure) {
      serializer.setUseSecureCookie(true);
    }
    return serializer;
  }
}
