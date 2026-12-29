package pl.lilimi.auth.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class AccountEmailPreparationServiceIntegrationTest {

  @Autowired
  private AccountEmailPreparationService service;

  @Autowired
  private AccountEmailRepository queue;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private TransactionTemplate transactions;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private Clock clock;

  @Autowired
  private AccountEmailProcessor processor;

  @MockitoBean
  private JavaMailSender mailSender;

  @MockitoSpyBean
  private PasswordResetService passwordResetService;

  private UUID accountId;

  @AfterEach
  void removeTestAccount() {
    if (accountId != null) {
      jdbc.update(
        "DELETE FROM user_accounts WHERE id = ?",
        accountId
      );
    }
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldCommitClaimAndHashedTokenTogether(
    AccountEmailType type
  ) {
    var id = enqueueEmail(type);

    var prepared = service.prepare(id).orElseThrow();

    assertThat(prepared.rawToken())
      .matches("[A-Za-z0-9_-]{43}");

    var storedHash = jdbc.queryForObject(
      tokenHashQuery(type),
      String.class,
      accountId
    );

    assertThat(storedHash)
      .isEqualTo(hash(prepared.rawToken()))
      .isNotEqualTo(prepared.rawToken());

    var entry = jdbc.queryForMap("""
      SELECT status, attempts, claim_token
      FROM account_emails
      WHERE id = ?
      """, id);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token"))
      .isEqualTo(prepared.claim().token());
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldRollbackClaimAndTokenTogether(
    AccountEmailType type
  ) {
    var id = enqueueEmail(type);

    transactions.executeWithoutResult(status -> {
      var prepared = service.prepare(id);

      assertThat(prepared).isPresent();

      accounts.flush();

      assertThat(countTokens(type)).isEqualTo(1);

      status.setRollbackOnly();
    });

    assertThat(countTokens(type)).isZero();

    var entry = jdbc.queryForMap("""
      SELECT status, attempts, claim_token, lease_until
      FROM account_emails
      WHERE id = ?
      """, id);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(0);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
  }

  @Test
  void shouldCancelPasswordResetAfterCredentialsChange() {
    var id = enqueueEmail(AccountEmailType.PASSWORD_RESET);

    transactions.executeWithoutResult(_ -> {
      var account = accounts.findByIdForUpdate(accountId)
        .orElseThrow();

      account.changePasswordHash("updated-password-hash");
    });

    assertThat(service.prepare(id)).isEmpty();

    assertThat(countTokens(AccountEmailType.PASSWORD_RESET))
      .isZero();

    var entry = jdbc.queryForMap("""
      SELECT status, last_error_code
      FROM account_emails
      WHERE id = ?
      """, id);

    assertThat(entry.get("status")).isEqualTo("CANCELLED");
    assertThat(entry.get("last_error_code"))
      .isEqualTo("REQUEST_OBSOLETE");
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldSendEmailOutsideTransactionAfterTokenCommit(
    AccountEmailType type
  ) {
    var id = enqueueEmail(type);

    doAnswer(_ -> {
      assertThat(
        TransactionSynchronizationManager.isActualTransactionActive()
      ).isFalse();

      assertThat(countTokens(type)).isEqualTo(1);

      var entry = jdbc.queryForMap("""
      SELECT status, attempts, claim_token, sent_at
      FROM account_emails
      WHERE id = ?
      """, id);

      assertThat(entry.get("status")).isEqualTo("PROCESSING");
      assertThat(entry.get("attempts")).isEqualTo(1);
      assertThat(entry.get("claim_token")).isNotNull();
      assertThat(entry.get("sent_at")).isNull();

      return null;
    }).when(mailSender).send(any(SimpleMailMessage.class));

    transactions.executeWithoutResult(_ -> {
      assertThat(
        TransactionSynchronizationManager.isActualTransactionActive()
      ).isTrue();

      processor.process(id);

      assertThat(
        TransactionSynchronizationManager.isActualTransactionActive()
      ).isTrue();
    });

    verify(mailSender).send(any(SimpleMailMessage.class));

    var entry = jdbc.queryForMap("""
    SELECT status, sent_at, claim_token, lease_until
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("SENT");
    assertThat(entry.get("sent_at")).isNotNull();
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldPreserveCommittedTokenAndScheduleRetryAfterMailFailure(
    AccountEmailType type
  ) {
    var id = enqueueEmail(type);

    doThrow(new MailSendException("SMTP unavailable"))
      .when(mailSender)
      .send(any(SimpleMailMessage.class));

    processor.process(id);

    verify(mailSender).send(any(SimpleMailMessage.class));

    assertThat(countTokens(type)).isEqualTo(1);

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, available_at, created_at,
           claim_token, lease_until, last_error_code, sent_at
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("MAIL_SEND_FAILED");
    assertThat(entry.get("sent_at")).isNull();
  }

  @Test
  void shouldRollbackTokenAndRecordPreparationFailureSeparately() {
    var id = enqueueEmail(AccountEmailType.PASSWORD_RESET);
    var tokenPersisted = new AtomicBoolean();

    doAnswer(invocation -> {
      invocation.callRealMethod();
      accounts.flush();

      assertThat(countTokens(AccountEmailType.PASSWORD_RESET))
        .isEqualTo(1);

      tokenPersisted.set(true);

      throw new IllegalStateException(
        "Simulated failure after token persistence"
      );
    }).when(passwordResetService).issueToken(accountId);

    processor.process(id);

    assertThat(tokenPersisted).isTrue();

    assertThat(countTokens(AccountEmailType.PASSWORD_RESET))
      .isZero();

    verifyNoInteractions(mailSender);

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until,
           last_error_code, sent_at
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("TOKEN_PREPARATION_FAILED");
    assertThat(entry.get("sent_at")).isNull();
  }

  private UUID enqueueEmail(AccountEmailType type) {
    return transactions.execute(_ -> {
      var account = new UserAccount(
        "preparation-" + UUID.randomUUID() + "@example.com",
        "test-password-hash",
        UserRole.CUSTOMER
      );

      if (type == AccountEmailType.EMAIL_VERIFICATION) {
        account.requireEmailVerification();
      }

      accounts.saveAndFlush(account);
      accountId = account.getId();

      var now = clock.instant();

      return queue.enqueue(
        account,
        type,
        "pl",
        now,
        now.plusSeconds(1800)
      );
    });
  }

  private String tokenHashQuery(AccountEmailType type) {
    return switch (type) {
      case PASSWORD_RESET -> """
        SELECT token_hash
        FROM password_reset_tokens
        WHERE account_id = ?
        """;
      case EMAIL_VERIFICATION -> """
        SELECT token_hash
        FROM email_verification_tokens
        WHERE account_id = ?
        """;
    };
  }

  private long countTokens(AccountEmailType type) {
    var sql = switch (type) {
      case PASSWORD_RESET -> """
        SELECT COUNT(*)
        FROM password_reset_tokens
        WHERE account_id = ?
        """;
      case EMAIL_VERIFICATION -> """
        SELECT COUNT(*)
        FROM email_verification_tokens
        WHERE account_id = ?
        """;
    };

    return Objects.requireNonNull(
      jdbc.queryForObject(sql, Long.class, accountId),
      "Token count must not be null"
    );
  }

  private String hash(String rawToken) {
    try {
      var digest = MessageDigest.getInstance("SHA-256")
        .digest(rawToken.getBytes(StandardCharsets.UTF_8));

      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }
}
