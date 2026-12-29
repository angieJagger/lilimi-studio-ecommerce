package pl.lilimi.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockReset;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.application.AccountMailService;
import pl.lilimi.auth.application.PasswordResetRequestService;
import pl.lilimi.auth.application.PasswordResetService;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = {
  "lilimi.mail.account.enabled=true"
})
@Import(PostgresTestConfiguration.class)
class QueuedPasswordResetIntegrationTest {

  private static final String NEW_PASSWORD = "Changed-password-2026!";

  private final String email =
    "queued-reset-" + UUID.randomUUID() + "@example.com";

  @Autowired
  private PasswordResetRequestService requests;

  @Autowired
  private PasswordResetService resetService;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private PasswordEncoder passwordEncoder;

  @Autowired
  private JdbcTemplate jdbc;

  @MockitoBean
  private AccountMailService mailService;

  @MockitoBean(
    name = "accountEmailExecutor",
    enforceOverride = true
  )
  private ThreadPoolTaskExecutor executor;

  @MockitoBean(
    name = "accountEmailScheduler",
    enforceOverride = true,
    reset = MockReset.NONE
  )
  private ThreadPoolTaskScheduler scheduler;

  private UUID accountId;

  @BeforeEach
  void createCustomer() {
    accountId = accounts.saveAndFlush(new UserAccount(
      email,
      "{noop}unused-test-password",
      UserRole.CUSTOMER
    )).getId();
  }

  @AfterEach
  void removeTestAccount() {
    jdbc.update("DELETE FROM user_accounts WHERE id = ?", accountId);
  }

  @Test
  void shouldDeliverWorkingResetLinkInBackground() {
    requests.requestReset(email, "pl");

    verifyNoInteractions(mailService);
    assertThat(emailStatus()).isEqualTo("PENDING");

    runQueuedTask();

    var token = ArgumentCaptor.forClass(String.class);
    verify(mailService)
      .sendPasswordReset(eq(email), token.capture(), eq("pl"));
    assertThat(emailStatus()).isEqualTo("SENT");

    resetService.resetPassword(token.getValue(), NEW_PASSWORD);

    var account = accounts.findById(accountId).orElseThrow();
    assertThat(passwordEncoder.matches(
      NEW_PASSWORD,
      account.getPasswordHash()
    )).isTrue();
  }

  @Test
  void shouldKeepRequestForRetryWhenMailServerIsUnavailable() {
    doThrow(new MailSendException("Test-only SMTP failure"))
      .when(mailService)
      .sendPasswordReset(anyString(), anyString(), anyString());

    requests.requestReset(email, "pl");
    runQueuedTask();

    assertThat(emailStatus()).isEqualTo("PENDING");
  }

  @Test
  void shouldIgnoreUnknownEmailWithoutSchedulingDelivery() {
    requests.requestReset("missing-" + email, "pl");

    verifyNoInteractions(executor, mailService);
  }

  private void runQueuedTask() {
    var task = ArgumentCaptor.forClass(Runnable.class);
    verify(executor).execute(task.capture());
    task.getValue().run();
  }

  private String emailStatus() {
    return jdbc.queryForObject("""
      SELECT status
      FROM account_emails
      WHERE account_id = ?
        AND email_type = 'PASSWORD_RESET'
      """, String.class, accountId);
  }
}
