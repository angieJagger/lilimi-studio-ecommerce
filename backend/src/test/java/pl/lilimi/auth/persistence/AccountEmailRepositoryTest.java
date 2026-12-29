package pl.lilimi.auth.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.domain.AccountEmailRetryPolicy;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class AccountEmailRepositoryTest {

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Instant EXPIRES_AT =
    NOW.plusSeconds(1800);

  @Autowired
  private AccountEmailRepository queue;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private TransactionTemplate transactions;

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldEnqueueAccountEmailWithInitialState(
    AccountEmailType type
  ) {
    var account = createAccount();

    var id = queue.enqueue(
      account,
      type,
      "pl",
      NOW,
      EXPIRES_AT
    );

    var entry = jdbc.queryForMap("""
      SELECT account_id, email_type, language,
             credentials_version, status, attempts,
             created_at, available_at, expires_at,
             sent_at, claim_token, lease_until, last_error_code
      FROM account_emails
      WHERE id = ?
      """, id);

    assertThat(entry.get("account_id")).isEqualTo(account.getId());
    assertThat(entry.get("email_type")).isEqualTo(type.name());
    assertThat(entry.get("language")).isEqualTo("pl");
    assertThat(entry.get("credentials_version"))
      .isEqualTo(account.getCredentialsVersion());

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(0);

    assertThat(entry.get("created_at")).isEqualTo(Timestamp.from(NOW));
    assertThat(entry.get("available_at")).isEqualTo(Timestamp.from(NOW));
    assertThat(entry.get("expires_at")).isEqualTo(Timestamp.from(EXPIRES_AT));

    assertThat(entry.get("sent_at")).isNull();
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isNull();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void shouldRequireExistingTransaction() {
    var account = new UserAccount(
      "queue@example.com",
      "test-password-hash",
      UserRole.CUSTOMER
    );

    assertThatThrownBy(() -> queue.enqueue(
      account,
      AccountEmailType.PASSWORD_RESET,
      "en",
      NOW,
      EXPIRES_AT
    )).isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void shouldRejectInvalidExpirationTime() {
    var account = createAccount();

    assertThatThrownBy(() -> queue.enqueue(
      account,
      AccountEmailType.PASSWORD_RESET,
      "pl",
      NOW,
      NOW
    ))
      .isInstanceOf(InvalidDataAccessApiUsageException.class)
      .hasCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRollbackQueuedEmailWithAccountTransaction() {
    var account = createAccount();

    var id = queue.enqueue(
      account,
      AccountEmailType.EMAIL_VERIFICATION,
      "pl",
      NOW,
      EXPIRES_AT
    );

    TestTransaction.flagForRollback();
    TestTransaction.end();

    assertThat(jdbc.queryForObject("""
      SELECT COUNT(*)
      FROM account_emails
      WHERE id = ?
      """, Long.class, id))
      .isZero();

    assertThat(accounts.existsById(account.getId())).isFalse();
  }

  @Test
  void shouldReturnZeroWhenNoEmailsWereRequested() {
    var account = createAccount();

    assertThat(queue.countRequestedAfter(
      account.getId(),
      AccountEmailType.PASSWORD_RESET,
      NOW.minusSeconds(60)
    )).isZero();
  }

  @Test
  void shouldCountOnlyRequestedEmailType() {
    var account = createAccount();

    queue.enqueue(account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT);

    queue.enqueue(account, AccountEmailType.PASSWORD_RESET,
      "en", NOW, EXPIRES_AT);

    queue.enqueue(account, AccountEmailType.EMAIL_VERIFICATION,
      "pl", NOW, EXPIRES_AT);

    assertThat(queue.countRequestedAfter(
      account.getId(),
      AccountEmailType.PASSWORD_RESET,
      NOW.minusSeconds(60)
    )).isEqualTo(2);
  }

  @Test
  void shouldCountOnlyEmailsForRequestedAccount() {
    var account = createAccount();

    var anotherAccount = accounts.saveAndFlush(new UserAccount(
      "another@example.com",
      "test-password-hash",
      UserRole.CUSTOMER
    ));

    queue.enqueue(account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT);

    queue.enqueue(anotherAccount, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT);

    assertThat(queue.countRequestedAfter(
      account.getId(),
      AccountEmailType.PASSWORD_RESET,
      NOW.minusSeconds(60)
    )).isEqualTo(1);
  }

  @Test
  void shouldExcludeEmailsAtOrBeforeTimeBoundary() {
    var account = createAccount();
    var boundary = NOW.minusSeconds(60);

    queue.enqueue(account, AccountEmailType.PASSWORD_RESET,
      "pl", boundary.minusSeconds(1), EXPIRES_AT);

    queue.enqueue(account, AccountEmailType.PASSWORD_RESET,
      "pl", boundary, EXPIRES_AT);

    queue.enqueue(account, AccountEmailType.PASSWORD_RESET,
      "pl", boundary.plusSeconds(1), EXPIRES_AT);

    assertThat(queue.countRequestedAfter(
      account.getId(),
      AccountEmailType.PASSWORD_RESET,
      boundary
    )).isEqualTo(1);
  }

  @Test
  void shouldCountFailedEmailOnlyOnceRegardlessOfDeliveryAttempts() {
    var account = createAccount();

    var id = queue.enqueue(
      account,
      AccountEmailType.PASSWORD_RESET,
      "pl",
      NOW,
      EXPIRES_AT
    );

    jdbc.update("""
    UPDATE account_emails
    SET status = 'FAILED',
        attempts = 3,
        last_error_code = 'SMTP_UNAVAILABLE'
    WHERE id = ?
    """, id);

    assertThat(queue.countRequestedAfter(
      account.getId(),
      AccountEmailType.PASSWORD_RESET,
      NOW.minusSeconds(60)
    )).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldClaimPendingEmail(AccountEmailType type) {
    var account = createAccount();

    var id = queue.enqueue(
      account, type, "pl", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(claim.id()).isEqualTo(id);
    assertThat(claim.accountId()).isEqualTo(account.getId());
    assertThat(claim.type()).isEqualTo(type);
    assertThat(claim.language()).isEqualTo("pl");
    assertThat(claim.credentialsVersion())
      .isEqualTo(account.getCredentialsVersion());
    assertThat(claim.token()).isNotNull();
    assertThat(claim.attempts()).isEqualTo(1);
    assertThat(claim.expiresAt()).isEqualTo(EXPIRES_AT);

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token")).isEqualTo(claim.token());
    assertThat(entry.get("lease_until"))
      .isEqualTo(Timestamp.from(NOW.plusSeconds(120)));
  }

  @Test
  void shouldNotClaimEmailBeforeAvailability() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    jdbc.update("""
    UPDATE account_emails
    SET available_at = ?
    WHERE id = ?
    """, Timestamp.from(NOW.plusSeconds(60)), id);

    assertThat(queue.claim(id, NOW)).isEmpty();
    assertThat(queue.claim(id, NOW.plusSeconds(60))).isPresent();
  }

  @Test
  void shouldNotClaimEmailWithActiveLease() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var firstClaim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.claim(id, NOW.plusSeconds(119))).isEmpty();

    var entry = jdbc.queryForMap("""
    SELECT attempts, claim_token
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token"))
      .isEqualTo(firstClaim.token());
  }

  @Test
  void shouldReclaimEmailWhenLeaseExpires() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var firstClaim = queue.claim(id, NOW).orElseThrow();

    var secondClaim = queue.claim(
      id, NOW.plusSeconds(120)
    ).orElseThrow();

    assertThat(secondClaim.token()).isNotEqualTo(firstClaim.token());
    assertThat(secondClaim.attempts()).isEqualTo(2);
    assertThat(secondClaim.id()).isEqualTo(firstClaim.id());
  }

  @Test
  void shouldCancelExpiredPendingEmail() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    assertThat(queue.claim(id, EXPIRES_AT)).isEmpty();
    assertThat(queue.claim(id, EXPIRES_AT.plusSeconds(1))).isEmpty();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until,
           last_error_code, sent_at
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("CANCELLED");
    assertThat(entry.get("attempts")).isEqualTo(0);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isEqualTo("REQUEST_EXPIRED");
    assertThat(entry.get("sent_at")).isNull();
  }

  @Test
  void shouldFailAbandonedEmailAfterMaximumAttempts() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    jdbc.update("""
    UPDATE account_emails
    SET attempts = ?
    WHERE id = ?
    """, AccountEmailRetryPolicy.MAX_ATTEMPTS - 1, id);

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.claim(id, NOW.plusSeconds(120))).isEmpty();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token,
           lease_until, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("FAILED");
    assertThat(entry.get("attempts"))
      .isEqualTo(AccountEmailRetryPolicy.MAX_ATTEMPTS);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("ATTEMPTS_EXHAUSTED");

    assertThat(queue.complete(claim, NOW.plusSeconds(121))).isFalse();
  }

  @Test
  void shouldPreserveActiveLeaseWhenRequestExpires() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, NOW.plusSeconds(30)
    );

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.claim(id, NOW.plusSeconds(31))).isEmpty();

    var entry = jdbc.queryForMap("""
    SELECT status, claim_token, lease_until, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("claim_token")).isEqualTo(claim.token());
    assertThat(entry.get("lease_until"))
      .isEqualTo(Timestamp.from(NOW.plusSeconds(120)));
    assertThat(entry.get("last_error_code")).isNull();

    assertThat(queue.claim(id, NOW.plusSeconds(120))).isEmpty();

    var finalStatus = jdbc.queryForObject("""
    SELECT status
    FROM account_emails
    WHERE id = ?
    """, String.class, id);

    assertThat(finalStatus).isEqualTo("CANCELLED");
  }

  @Test
  void shouldPrioritizeExpirationOverExhaustedAttempts() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, NOW.plusSeconds(60)
    );

    jdbc.update("""
    UPDATE account_emails
    SET attempts = ?
    WHERE id = ?
    """, AccountEmailRetryPolicy.MAX_ATTEMPTS - 1, id);

    queue.claim(id, NOW).orElseThrow();

    assertThat(queue.claim(id, NOW.plusSeconds(120))).isEmpty();

    var entry = jdbc.queryForMap("""
    SELECT status, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("CANCELLED");
    assertThat(entry.get("last_error_code")).isEqualTo("REQUEST_EXPIRED");
  }

  @ParameterizedTest
  @ValueSource(strings = {"SENT", "FAILED", "CANCELLED"})
  void shouldNotClaimEmailInTerminalState(String status) {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, EXPIRES_AT
    );

    jdbc.update("""
    UPDATE account_emails
    SET status = ?,
        sent_at = CASE WHEN ? = 'SENT' THEN created_at ELSE NULL END
    WHERE id = ?
    """, status, status, id);

    assertThat(queue.claim(id, NOW)).isEmpty();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void shouldAllowOnlyOneConcurrentClaim() throws Exception {
    var account = new UserAccount(
      "concurrent-" + UUID.randomUUID() + "@example.com",
      "test-password-hash",
      UserRole.CUSTOMER
    );

    var id = transactions.execute(_ -> {
      accounts.saveAndFlush(account);

      return queue.enqueue(
        account,
        AccountEmailType.PASSWORD_RESET,
        "pl",
        NOW,
        EXPIRES_AT
      );
    });

    var ready = new CountDownLatch(2);
    var start = new CountDownLatch(1);

    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<Boolean> worker = () -> {
        ready.countDown();

        if (!start.await(10, TimeUnit.SECONDS)) {
          throw new IllegalStateException(
            "Concurrent claim start timed out"
          );
        }

        return queue.claim(id, NOW).isPresent();
      };

      var first = executor.submit(worker);
      var second = executor.submit(worker);

      try {
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        var results = List.of(
          first.get(20, TimeUnit.SECONDS),
          second.get(20, TimeUnit.SECONDS)
        );

        assertThat(results)
          .containsExactlyInAnyOrder(true, false);

        var entry = jdbc.queryForMap("""
        SELECT status, attempts, claim_token
        FROM account_emails
        WHERE id = ?
        """, id);

        assertThat(entry.get("status")).isEqualTo("PROCESSING");
        assertThat(entry.get("attempts")).isEqualTo(1);
        assertThat(entry.get("claim_token")).isNotNull();
      } finally {
        start.countDown();
        executor.shutdownNow();
      }
    } finally {
      jdbc.update(
        "DELETE FROM user_accounts WHERE id = ?",
        account.getId()
      );
    }
  }

  @Test
  void shouldCompleteClaimedEmail() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();
    var sentAt = NOW.plusSeconds(5);

    assertThat(queue.complete(claim, sentAt)).isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, sent_at, attempts, claim_token,
           lease_until, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("SENT");
    assertThat(entry.get("sent_at")).isEqualTo(Timestamp.from(sentAt));
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isNull();
  }

  @Test
  void shouldNotCompleteEmailTwice() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();
    var sentAt = NOW.plusSeconds(5);

    assertThat(queue.complete(claim, sentAt)).isTrue();
    assertThat(queue.complete(claim, NOW.plusSeconds(10))).isFalse();

    var storedSentAt = jdbc.queryForObject("""
    SELECT sent_at
    FROM account_emails
    WHERE id = ?
    """, Timestamp.class, id);

    assertThat(storedSentAt).isEqualTo(Timestamp.from(sentAt));
  }

  @Test
  void shouldRejectCompletionFromStaleWorker() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var firstClaim = queue.claim(id, NOW).orElseThrow();

    var secondClaim = queue.claim(
      id, NOW.plusSeconds(120)
    ).orElseThrow();

    assertThat(queue.complete(
      firstClaim, NOW.plusSeconds(121)
    )).isFalse();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, sent_at
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("attempts")).isEqualTo(2);
    assertThat(entry.get("claim_token")).isEqualTo(secondClaim.token());
    assertThat(entry.get("sent_at")).isNull();

    assertThat(queue.complete(
      secondClaim, NOW.plusSeconds(122)
    )).isTrue();
  }

  @Test
  void shouldAcceptLateCompletionBeforeAnotherWorkerReclaimsEmail() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.complete(
      claim, NOW.plusSeconds(121)
    )).isTrue();

    assertThat(queue.claim(id, NOW.plusSeconds(122))).isEmpty();
  }

  @Test
  void shouldScheduleRetryAfterFailedDelivery() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();
    var failedAt = NOW.plusSeconds(5);

    assertThat(queue.recordFailure(
      claim, failedAt, "SMTP_UNAVAILABLE"
    )).isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, available_at, claim_token,
           lease_until, last_error_code, sent_at
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("available_at"))
      .isEqualTo(Timestamp.from(failedAt.plusSeconds(30)));
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("SMTP_UNAVAILABLE");
    assertThat(entry.get("sent_at")).isNull();

    assertThat(queue.claim(id, failedAt.plusSeconds(29))).isEmpty();

    var retry = queue.claim(
      id, failedAt.plusSeconds(30)
    ).orElseThrow();

    assertThat(retry.attempts()).isEqualTo(2);
    assertThat(retry.token()).isNotEqualTo(claim.token());
  }

  @Test
  void shouldMarkEmailAsFailedAfterMaximumAttempts() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    jdbc.update("""
    UPDATE account_emails
    SET attempts = ?
    WHERE id = ?
    """, AccountEmailRetryPolicy.MAX_ATTEMPTS - 1, id);

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.recordFailure(
      claim, NOW, "SMTP_UNAVAILABLE"
    )).isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token,
           lease_until, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("FAILED");
    assertThat(entry.get("attempts"))
      .isEqualTo(AccountEmailRetryPolicy.MAX_ATTEMPTS);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("SMTP_UNAVAILABLE");

    assertThat(queue.claim(id, NOW.plusSeconds(600))).isEmpty();
  }

  @Test
  void shouldFailEmailWhenRetryWouldReachExpiration() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, NOW.plusSeconds(30)
    );

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.recordFailure(
      claim, NOW, "SMTP_TIMEOUT"
    )).isTrue();

    var status = jdbc.queryForObject("""
    SELECT status
    FROM account_emails
    WHERE id = ?
    """, String.class, id);

    assertThat(status).isEqualTo("FAILED");
  }

  @Test
  void shouldRejectFailureFromStaleWorker() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var firstClaim = queue.claim(id, NOW).orElseThrow();

    var secondClaim = queue.claim(
      id, NOW.plusSeconds(120)
    ).orElseThrow();

    assertThat(queue.recordFailure(
      firstClaim, NOW.plusSeconds(121), "SMTP_TIMEOUT"
    )).isFalse();

    var entry = jdbc.queryForMap("""
    SELECT status, claim_token, attempts, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("claim_token")).isEqualTo(secondClaim.token());
    assertThat(entry.get("attempts")).isEqualTo(2);
    assertThat(entry.get("last_error_code")).isNull();
  }

  @Test
  void shouldClearPreviousErrorAfterSuccessfulRetry() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var firstClaim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.recordFailure(
      firstClaim, NOW, "SMTP_TIMEOUT"
    )).isTrue();

    var retry = queue.claim(
      id, NOW.plusSeconds(30)
    ).orElseThrow();

    assertThat(queue.complete(
      retry, NOW.plusSeconds(31)
    )).isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("SENT");
    assertThat(entry.get("attempts")).isEqualTo(2);
    assertThat(entry.get("last_error_code")).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "",
    "smtp timeout",
    "customer@example.com"
  })
  void shouldRejectInvalidErrorCode(String errorCode) {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThatThrownBy(() ->
      queue.recordFailure(claim, NOW, errorCode)
    )
      .isInstanceOf(InvalidDataAccessApiUsageException.class)
      .hasCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldFindDueEmailsInChronologicalOrder() {
    var account = createAccount();

    var later = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW.plusSeconds(10), EXPIRES_AT
    );

    var earlier = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, EXPIRES_AT
    );

    queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW.plusSeconds(60), EXPIRES_AT
    );

    var result = queue.findDueEmails(
      NOW.plusSeconds(10), Optional.empty(), 10
    );

    assertThat(result).containsExactly(
      new AccountEmailRepository.ScheduledEmail(earlier, NOW),
      new AccountEmailRepository.ScheduledEmail(
        later, NOW.plusSeconds(10)
      )
    );
  }

  @Test
  void shouldFindExpiredLeaseAndExcludeActiveLease() {
    var account = createAccount();

    var abandoned = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var active = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, EXPIRES_AT
    );

    queue.claim(abandoned, NOW).orElseThrow();
    queue.claim(active, NOW.plusSeconds(30)).orElseThrow();

    var result = queue.findDueEmails(
      NOW.plusSeconds(120), Optional.empty(), 10
    );

    assertThat(result).containsExactly(
      new AccountEmailRepository.ScheduledEmail(
        abandoned, NOW.plusSeconds(120)
      )
    );
  }

  @Test
  void shouldFindExpiredPendingEmailBeforeNextScheduledAttempt() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, NOW.plusSeconds(30)
    );

    jdbc.update("""
    UPDATE account_emails
    SET available_at = ?
    WHERE id = ?
    """, Timestamp.from(NOW.plusSeconds(60)), id);

    var result = queue.findDueEmails(
      NOW.plusSeconds(30), Optional.empty(), 10
    );

    assertThat(result).containsExactly(
      new AccountEmailRepository.ScheduledEmail(
        id, NOW.plusSeconds(30)
      )
    );
  }

  @ParameterizedTest
  @ValueSource(strings = {"SENT", "FAILED", "CANCELLED"})
  void shouldExcludeTerminalEmailsFromRecovery(String status) {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    jdbc.update("""
    UPDATE account_emails
    SET status = ?,
        sent_at = CASE WHEN ? = 'SENT' THEN created_at ELSE NULL END
    WHERE id = ?
    """, status, status, id);

    assertThat(queue.findDueEmails(
      NOW, Optional.empty(), 10
    )).isEmpty();
  }

  @Test
  void shouldPaginateEmailsWithIdenticalExecutionTime() {
    var account = createAccount();

    var firstId = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var secondId = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, EXPIRES_AT
    );

    var firstPage = queue.findDueEmails(
      NOW, Optional.empty(), 1
    );

    assertThat(firstPage).hasSize(1);

    var secondPage = queue.findDueEmails(
      NOW, Optional.of(firstPage.getLast()), 1
    );

    assertThat(secondPage).hasSize(1);

    assertThat(List.of(
      firstPage.getFirst().id(),
      secondPage.getFirst().id()
    )).containsExactlyInAnyOrder(firstId, secondId);

    var thirdPage = queue.findDueEmails(
      NOW, Optional.of(secondPage.getLast()), 1
    );

    assertThat(thirdPage).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void shouldRejectInvalidRecoveryBatchSize(int limit) {
    assertThatThrownBy(() ->
      queue.findDueEmails(NOW, Optional.empty(), limit)
    )
      .isInstanceOf(InvalidDataAccessApiUsageException.class)
      .hasCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldCancelObsoleteEmail() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.PASSWORD_RESET,
      "pl", NOW, EXPIRES_AT
    );

    var claim = queue.claim(id, NOW).orElseThrow();

    assertThat(queue.cancelObsolete(claim)).isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until,
           last_error_code, sent_at
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("CANCELLED");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code"))
      .isEqualTo("REQUEST_OBSOLETE");
    assertThat(entry.get("sent_at")).isNull();

    assertThat(queue.cancelObsolete(claim)).isFalse();
    assertThat(queue.complete(claim, NOW)).isFalse();
    assertThat(queue.claim(id, NOW.plusSeconds(180))).isEmpty();
  }

  @Test
  void shouldRejectCancellationFromStaleWorker() {
    var account = createAccount();

    var id = queue.enqueue(
      account, AccountEmailType.EMAIL_VERIFICATION,
      "en", NOW, EXPIRES_AT
    );

    var firstClaim = queue.claim(id, NOW).orElseThrow();

    var secondClaim = queue.claim(
      id, NOW.plusSeconds(120)
    ).orElseThrow();

    assertThat(queue.cancelObsolete(firstClaim)).isFalse();

    var entry = jdbc.queryForMap("""
    SELECT status, claim_token, last_error_code
    FROM account_emails
    WHERE id = ?
    """, id);

    assertThat(entry.get("status")).isEqualTo("PROCESSING");
    assertThat(entry.get("claim_token")).isEqualTo(secondClaim.token());
    assertThat(entry.get("last_error_code")).isNull();

    assertThat(queue.complete(
      secondClaim, NOW.plusSeconds(121)
    )).isTrue();
  }

  private UserAccount createAccount() {
    var account = new UserAccount(
      "queue@example.com",
      "test-password-hash",
      UserRole.CUSTOMER
    );

    account.changePasswordHash("updated-test-password-hash");

    return accounts.saveAndFlush(account);
  }
}
