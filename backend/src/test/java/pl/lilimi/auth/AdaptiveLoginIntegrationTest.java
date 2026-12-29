package pl.lilimi.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;
import pl.lilimi.security.turnstile.TurnstileClient;
import pl.lilimi.security.turnstile.TurnstileVerificationResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
  "lilimi.security.login.account-attempts=2",
  "lilimi.security.login.verified-account-attempts=1",
  "lilimi.security.login.source-attempts=10",
  "lilimi.security.login.window-seconds=300",
  "lilimi.security.turnstile.enabled=true",
  "lilimi.security.turnstile.site-key=test-only-site-key",
  "lilimi.security.turnstile.secret-key=test-only-secret",
  "lilimi.security.turnstile.allowed-hostnames=localhost"
})
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class AdaptiveLoginIntegrationTest {

  private static final String EMAIL = "adaptive-admin@example.com";
  private static final String PASSWORD = "Test-only-password-2026!";
  private static final String TOKEN = "test-only-login-token";

  @Autowired
  private MockMvc mvc;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private PasswordEncoder passwords;

  @MockitoBean
  private TurnstileClient turnstileClient;

  @Test
  void shouldRequireMfaAfterSuccessfulVerifiedLoginAndReleaseVerifiedAttempt()
    throws Exception {

    accounts.saveAndFlush(new UserAccount(
      EMAIL,
      passwords.encode(PASSWORD),
      UserRole.ADMIN
    ));

    for (int i = 0; i < 2; i++) {
      mvc.perform(login("incorrect-password"))
        .andExpect(status().isUnauthorized());
    }

    mvc.perform(login(PASSWORD))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code")
        .value("LOGIN_VERIFICATION_REQUIRED"));

    verifyNoInteractions(turnstileClient);

    when(turnstileClient.verify(TOKEN))
      .thenReturn(successfulVerification());

    var result = mvc.perform(
        login(PASSWORD).header("X-Turnstile-Token", TOKEN)
      )
      .andExpect(status().isAccepted())
      .andExpect(header().string("Cache-Control", "no-store"))
      .andReturn();

    verify(turnstileClient).verify(TOKEN);

    var session = result.getResponse().getCookie("JSESSIONID");

    assertThat(session).isNotNull();

    mvc.perform(get("/api/auth/session").cookie(session))
      .andExpect(status().isNoContent())
      .andExpect(header().string("X-MFA-Required", "true"));

    mvc.perform(get("/api/auth/me").cookie(session))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));

    mvc.perform(login(PASSWORD))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code")
        .value("LOGIN_VERIFICATION_REQUIRED"));

    String nextToken = "test-only-next-login-token";

    when(turnstileClient.verify(nextToken))
      .thenReturn(successfulVerification());

    mvc.perform(
        login("incorrect-password")
          .header("X-Turnstile-Token", nextToken)
      )
      .andExpect(status().isUnauthorized());

    verify(turnstileClient).verify(nextToken);
  }

  private MockHttpServletRequestBuilder login(String password) {
    return post("/api/auth/login")
      .with(csrf())
      .param("email", EMAIL)
      .param("password", password);
  }

  private TurnstileVerificationResponse successfulVerification() {
    return new TurnstileVerificationResponse(
      true,
      "localhost",
      "login",
      List.of()
    );
  }
}
