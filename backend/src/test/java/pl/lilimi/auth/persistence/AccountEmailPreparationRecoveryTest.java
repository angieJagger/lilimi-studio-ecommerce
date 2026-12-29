package pl.lilimi.auth.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.domain.AccountEmailRetryPolicy;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class AccountEmailPreparationRecoveryTest {

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Instant EXPIRES_AT =
    NOW.plusSeconds(1800);

  @Autowired
  private AccountEmailRepository queue;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private TransactionTemplate transactions;

  @Autowired
  private JdbcTemplate jdbc;

  private UUID accountId;
  private UUID emailId;

  @BeforeEach
  void setUp() {
    emailId = transactions.execute(_ -> {
      var account = new UserAccount(
        "recovery-" + UUID.randomUUID() + "@example.com",
        "test-password-hash",
        UserRole.CUSTOMER
      );

      accounts.saveAndFlush(account);
      accountId = account.getId();

      return queue.enqueue(
        account,
        AccountEmailType.PASSWORD_RESET,
        "pl",
        NOW,
        EXPIRES_AT
      );
    });
  }

  @AfterEach
  void removeTestAccount() {
    if (accountId != null) {
      jdbc.update(
        "DELETE FROM user_accounts WHERE id = ?",
        accountId
      );
    }
  }

  @Test
  void shouldRecordPreparationFailureAfterRollback() {
    var claim = claimAndRollback();

    assertThat(attempts()).isZero();

    assertThat(queue.recordPreparationFailure(
      claim, NOW
    )).isTrue();

    var entry = jdbc.queryForMap("""
      SELECT status, attempts, available_at,
             claim_token, lease_until, last_error_code
      FROM account_emails
      WHERE id = ?
      """, emailId);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("available_at"))
      .isEqualTo(Timestamp.from(NOW.plusSeconds(30)));
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("TOKEN_PREPARATION_FAILED");
  }

  @Test
  void shouldNotRecordSamePreparationFailureTwice() {
    var claim = claimAndRollback();

    assertThat(queue.recordPreparationFailure(
      claim, NOW
    )).isTrue();

    assertThat(queue.recordPreparationFailure(
      claim, NOW.plusSeconds(60)
    )).isFalse();

    assertThat(attempts()).isEqualTo(1);
  }

  @Test
  void shouldRejectFailureAfterAnotherWorkerClaimsEmail() {
    var rolledBackClaim = claimAndRollback();

    var activeClaim = queue.claim(
      emailId, NOW.plusSeconds(1)
    ).orElseThrow();

    assertThat(queue.recordPreparationFailure(
      rolledBackClaim, NOW.plusSeconds(2)
    )).isFalse();

    var entry = jdbc.queryForMap("""
      SELECT status, attempts, claim_token, last_error_code
      FROM account_emails
      WHERE id = ?
      """, emailId);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token"))
      .isEqualTo(activeClaim.token());
    assertThat(entry.get("last_error_code")).isNull();
  }

  @Test
  void shouldFailEmailAfterMaximumPreparationAttempts() {
    jdbc.update("""
      UPDATE account_emails
      SET attempts = ?
      WHERE id = ?
      """, AccountEmailRetryPolicy.MAX_ATTEMPTS - 1, emailId);

    var claim = claimAndRollback();

    assertThat(queue.recordPreparationFailure(
      claim, NOW
    )).isTrue();

    var entry = jdbc.queryForMap("""
      SELECT status, attempts, last_error_code
      FROM account_emails
      WHERE id = ?
      """, emailId);

    assertThat(entry.get("status")).isEqualTo("FAILED");
    assertThat(entry.get("attempts"))
      .isEqualTo(AccountEmailRetryPolicy.MAX_ATTEMPTS);
    assertThat(entry.get("last_error_code"))
      .isEqualTo("TOKEN_PREPARATION_FAILED");

    assertThat(queue.claim(
      emailId, NOW.plusSeconds(600)
    )).isEmpty();
  }

  @Test
  void shouldNotRecordFailureForExpiredRequest() {
    var claim = claimAndRollback();

    assertThat(queue.recordPreparationFailure(
      claim, EXPIRES_AT
    )).isFalse();

    assertThat(attempts()).isZero();

    assertThat(queue.claim(emailId, EXPIRES_AT)).isEmpty();

    var status = jdbc.queryForObject("""
      SELECT status
      FROM account_emails
      WHERE id = ?
      """, String.class, emailId);

    assertThat(status).isEqualTo("CANCELLED");
  }

  private Claim claimAndRollback() {
    return transactions.execute(status -> {
      var claim = queue.claim(emailId, NOW).orElseThrow();

      status.setRollbackOnly();

      return claim;
    });
  }

  private long attempts() {
    return Objects.requireNonNull(
      jdbc.queryForObject("""
      SELECT attempts
      FROM account_emails
      WHERE id = ?
      """, Long.class, emailId),
      "Email attempt count must not be null"
    );
  }
}
