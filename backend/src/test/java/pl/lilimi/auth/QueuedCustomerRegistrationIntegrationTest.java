package pl.lilimi.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockReset;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.api.RegisterCustomerRequest;
import pl.lilimi.auth.application.AccountMailService;
import pl.lilimi.auth.application.CustomerRegistrationService;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@SpringBootTest(properties = {
  "lilimi.mail.account.enabled=true"
})
@Import(PostgresTestConfiguration.class)
class QueuedCustomerRegistrationIntegrationTest {

  private static final String PASSWORD =
    "Customer-test-password!";

  private final String email =
    "queued-registration-" + UUID.randomUUID() + "@example.com";

  @Autowired
  private CustomerRegistrationService registration;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private TransactionTemplate transactions;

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

  @AfterEach
  void removeTestAccount() {
    jdbc.update(
      "DELETE FROM user_accounts WHERE email = ?",
      email
    );
  }

  @Test
  void shouldQueueVerificationEmailAndDeliverOnlyAfterCommit() {
    var accountId = transactions.execute(_ -> {
      registration.register(request());

      var account = accounts.findByEmail(email).orElseThrow();

      assertThat(account.isEmailVerificationRequired()).isTrue();
      assertThat(account.isEmailVerified()).isFalse();

      assertThat(emailStatus(account.getId()))
        .isEqualTo("PENDING");

      assertThat(verificationTokenCount(account.getId()))
        .isZero();

      verify(executor, never()).execute(any(Runnable.class));
      verifyNoInteractions(mailService);

      return account.getId();
    });

    assertThat(accountId).isNotNull();

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(executor).execute(task.capture());
    verifyNoInteractions(mailService);

    assertThat(emailStatus(accountId)).isEqualTo("PENDING");
    assertThat(verificationTokenCount(accountId)).isZero();

    task.getValue().run();

    var token = ArgumentCaptor.forClass(String.class);

    verify(mailService).sendEmailVerification(
      eq(email),
      token.capture(),
      eq("pl")
    );

    verifyNoMoreInteractions(mailService);

    assertThat(token.getValue())
      .matches("[A-Za-z0-9_-]{43}");

    assertThat(emailStatus(accountId)).isEqualTo("SENT");
    assertThat(verificationTokenCount(accountId)).isEqualTo(1L);
  }

  @Test
  void shouldRollbackRegistrationWithoutSchedulingEmail() {
    var accountId = transactions.execute(status -> {
      registration.register(request());

      var account = accounts.findByEmail(email).orElseThrow();

      assertThat(emailStatus(account.getId()))
        .isEqualTo("PENDING");

      status.setRollbackOnly();

      return account.getId();
    });

    assertThat(accountId).isNotNull();
    assertThat(accounts.findByEmail(email)).isEmpty();

    var remainingEmails = jdbc.queryForObject("""
      SELECT COUNT(*)
      FROM account_emails
      WHERE account_id = ?
      """, Long.class, accountId);

    assertThat(remainingEmails).isZero();
    assertThat(verificationTokenCount(accountId)).isZero();

    verify(executor, never()).execute(any(Runnable.class));
    verifyNoInteractions(mailService);
  }

  private RegisterCustomerRequest request() {
    return new RegisterCustomerRequest(
      email,
      PASSWORD,
      "pl"
    );
  }

  private String emailStatus(UUID accountId) {
    return jdbc.queryForObject("""
      SELECT status
      FROM account_emails
      WHERE account_id = ?
        AND email_type = 'EMAIL_VERIFICATION'
        AND language = 'pl'
      """, String.class, accountId);
  }

  private Long verificationTokenCount(UUID accountId) {
    return jdbc.queryForObject("""
      SELECT COUNT(*)
      FROM email_verification_tokens
      WHERE account_id = ?
      """, Long.class, accountId);
  }
}
