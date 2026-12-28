package pl.lilimi.auth.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.auth.domain.AccountEmailRetryPolicy;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountEmailRepository {

  private static final Duration LEASE_DURATION = Duration.ofMinutes(2);

  private final JdbcTemplate jdbc;

  public AccountEmailRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public UUID enqueue(
    UserAccount account,
    AccountEmailType type,
    String language,
    Instant now,
    Instant expiresAt
  ) {
    Objects.requireNonNull(account, "Account is required");
    Objects.requireNonNull(account.getId(), "Account ID is required");
    Objects.requireNonNull(type, "Email type is required");
    Objects.requireNonNull(language, "Language is required");
    Objects.requireNonNull(now, "Current time is required");
    Objects.requireNonNull(expiresAt, "Expiration time is required");

    if (!expiresAt.isAfter(now)) {
      throw new IllegalArgumentException(
        "Expiration time must be after creation time"
      );
    }

    var id = UUID.randomUUID();

    jdbc.update("""
      INSERT INTO account_emails (
        id,
        account_id,
        email_type,
        language,
        credentials_version,
        created_at,
        available_at,
        expires_at
      )
      VALUES (?, ?, ?, ?, ?, ?, ?, ?)
      """,
      id,
      account.getId(),
      type.name(),
      language,
      account.getCredentialsVersion(),
      Timestamp.from(now),
      Timestamp.from(now),
      Timestamp.from(expiresAt)
    );

    return id;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public long countRequestedAfter(
    UUID accountId,
    AccountEmailType type,
    Instant after
  ) {
    Objects.requireNonNull(accountId, "Account ID is required");
    Objects.requireNonNull(type, "Email type is required");
    Objects.requireNonNull(after, "Starting time is required");

    return Objects.requireNonNull(jdbc.queryForObject("""
    SELECT COUNT(*)
    FROM account_emails
    WHERE account_id = ?
      AND email_type = ?
      AND created_at > ?
    """,
      Long.class,
      accountId,
      type.name(),
      Timestamp.from(after)
    ));
  }

  @Transactional
  public Optional<Claim> claim(UUID id, Instant now) {
    Objects.requireNonNull(id, "Email ID is required");
    Objects.requireNonNull(now, "Current time is required");

    var token = UUID.randomUUID();
    var timestamp = Timestamp.from(now);

    var claim = jdbc.query("""
    UPDATE account_emails
    SET status = 'PROCESSING',
        attempts = attempts + 1,
        claim_token = ?,
        lease_until = ?
    WHERE id = ?
      AND attempts < ?
      AND expires_at > ?
      AND (
        (status = 'PENDING' AND available_at <= ?)
        OR
        (status = 'PROCESSING' AND lease_until <= ?)
      )
    RETURNING id, account_id, email_type, language,
              credentials_version, claim_token, attempts, expires_at
    """,
      (rs, _) -> new Claim(
        rs.getObject("id", UUID.class),
        rs.getObject("account_id", UUID.class),
        AccountEmailType.valueOf(rs.getString("email_type")),
        rs.getString("language"),
        rs.getLong("credentials_version"),
        rs.getObject("claim_token", UUID.class),
        rs.getInt("attempts"),
        rs.getTimestamp("expires_at").toInstant()
      ),
      token,
      Timestamp.from(now.plus(LEASE_DURATION)),
      id,
      AccountEmailRetryPolicy.MAX_ATTEMPTS,
      timestamp,
      timestamp,
      timestamp
    ).stream().findFirst();

    if (claim.isEmpty()) {
      closeUnclaimableEmail(id, now);
    }

    return claim;
  }

  @Transactional
  public boolean complete(Claim claim, Instant now) {
    Objects.requireNonNull(claim, "Claim is required");
    Objects.requireNonNull(now, "Current time is required");

    return jdbc.update("""
    UPDATE account_emails
    SET status = 'SENT',
        sent_at = ?,
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = NULL
    WHERE id = ?
      AND status = 'PROCESSING'
      AND claim_token = ?
    """,
      Timestamp.from(now),
      claim.id(),
      claim.token()
    ) == 1;
  }

  @Transactional
  public boolean cancelObsolete(Claim claim) {
    Objects.requireNonNull(claim, "Claim is required");

    return jdbc.update("""
    UPDATE account_emails
    SET status = 'CANCELLED',
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = 'REQUEST_OBSOLETE'
    WHERE id = ?
      AND status = 'PROCESSING'
      AND claim_token = ?
    """,
      claim.id(),
      claim.token()
    ) == 1;
  }

  @Transactional
  public boolean recordFailure(
    Claim claim,
    Instant now,
    String errorCode
  ) {
    Objects.requireNonNull(claim, "Claim is required");
    Objects.requireNonNull(now, "Current time is required");

    if (errorCode == null || !errorCode.matches("[A-Z0-9_]{1,64}")) {
      throw new IllegalArgumentException("Invalid email error code");
    }

    var nextAttemptAt = AccountEmailRetryPolicy.nextAttemptAt(
      claim.attempts(),
      now,
      claim.expiresAt()
    );

    return jdbc.update("""
    UPDATE account_emails
    SET status = ?,
        available_at = ?,
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = ?
    WHERE id = ?
      AND status = 'PROCESSING'
      AND claim_token = ?
    """,
      nextAttemptAt.isPresent() ? "PENDING" : "FAILED",
      Timestamp.from(nextAttemptAt.orElse(now)),
      errorCode,
      claim.id(),
      claim.token()
    ) == 1;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean recordPreparationFailure(Claim claim, Instant now) {
    Objects.requireNonNull(claim, "Claim is required");
    Objects.requireNonNull(now, "Current time is required");

    var nextAttemptAt = AccountEmailRetryPolicy.nextAttemptAt(
      claim.attempts(),
      now,
      claim.expiresAt()
    );

    var timestamp = Timestamp.from(now);

    return jdbc.update("""
    UPDATE account_emails
    SET status = ?,
        attempts = attempts + 1,
        available_at = ?,
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = 'TOKEN_PREPARATION_FAILED'
    WHERE id = ?
      AND attempts = ?
      AND expires_at > ?
      AND (
        (status = 'PENDING' AND available_at <= ?)
        OR
        (status = 'PROCESSING' AND lease_until <= ?)
      )
    """,
      nextAttemptAt.isPresent() ? "PENDING" : "FAILED",
      Timestamp.from(nextAttemptAt.orElse(now)),
      claim.id(),
      claim.attempts() - 1,
      timestamp,
      timestamp,
      timestamp
    ) == 1;
  }

  private void closeUnclaimableEmail(UUID id, Instant now) {
    var timestamp = Timestamp.from(now);

    jdbc.update("""
    UPDATE account_emails
    SET status = CASE
          WHEN expires_at <= ? THEN 'CANCELLED'
          ELSE 'FAILED'
        END,
        last_error_code = CASE
          WHEN expires_at <= ? THEN 'REQUEST_EXPIRED'
          ELSE 'ATTEMPTS_EXHAUSTED'
        END,
        claim_token = NULL,
        lease_until = NULL
    WHERE id = ?
      AND (
        status = 'PENDING'
        OR (
          status = 'PROCESSING'
          AND lease_until <= ?
        )
      )
      AND (
        expires_at <= ?
        OR attempts >= ?
      )
    """,
      timestamp,
      timestamp,
      id,
      timestamp,
      timestamp,
      AccountEmailRetryPolicy.MAX_ATTEMPTS
    );
  }

  @Transactional(readOnly = true)
  public List<ScheduledEmail> findDueEmails(
    Instant now,
    Optional<ScheduledEmail> cursor,
    int limit
  ) {
    Objects.requireNonNull(now, "Current time is required");
    Objects.requireNonNull(cursor, "Cursor is required");

    if (limit <= 0) {
      throw new IllegalArgumentException("Limit must be positive");
    }

    var timestamp = Timestamp.from(now);

    return jdbc.query("""
    SELECT id, next_run_at
    FROM (
      SELECT id,
             LEAST(available_at, expires_at) AS next_run_at
      FROM account_emails
      WHERE status = 'PENDING'
        AND (available_at <= ? OR expires_at <= ?)

      UNION ALL

      SELECT id, lease_until AS next_run_at
      FROM account_emails
      WHERE status = 'PROCESSING'
        AND lease_until <= ?
    ) due
    WHERE (? OR (next_run_at, id) > (?, ?))
    ORDER BY next_run_at, id
    LIMIT ?
    """,
      (rs, _) -> new ScheduledEmail(
        rs.getObject("id", UUID.class),
        rs.getTimestamp("next_run_at").toInstant()
      ),
      timestamp,
      timestamp,
      timestamp,
      cursor.isEmpty(),
      cursor.map(ScheduledEmail::nextRunAt)
        .map(Timestamp::from)
        .orElse(null),
      cursor.map(ScheduledEmail::id).orElse(null),
      limit
    );
  }

  public record Claim(
    UUID id,
    UUID accountId,
    AccountEmailType type,
    String language,
    long credentialsVersion,
    UUID token,
    int attempts,
    Instant expiresAt
  ) {}

  public record ScheduledEmail(
    UUID id,
    Instant nextRunAt
  ) {}
}
