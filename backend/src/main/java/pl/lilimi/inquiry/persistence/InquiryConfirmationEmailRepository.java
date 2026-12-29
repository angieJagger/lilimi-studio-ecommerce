package pl.lilimi.inquiry.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.inquiry.domain.InquiryConfirmationRetryPolicy;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;


@Repository
public class InquiryConfirmationEmailRepository {

  private static final Duration LEASE_DURATION = Duration.ofMinutes(2);

  private final JdbcTemplate jdbc;

  public InquiryConfirmationEmailRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public boolean enqueue(UUID inquiryId) {
    Objects.requireNonNull(inquiryId, "Inquiry ID is required");

    return jdbc.update("""
      INSERT INTO inquiry_confirmation_emails (inquiry_id)
      VALUES (?)
      ON CONFLICT (inquiry_id) DO NOTHING
      """, inquiryId) == 1;
  }

  @Transactional
  public Optional<Claim> claim(UUID inquiryId, Instant now) {
    Objects.requireNonNull(inquiryId, "Inquiry ID is required");
    Objects.requireNonNull(now, "Current time is required");

    UUID token = UUID.randomUUID();

    var claim = jdbc.query("""
    UPDATE inquiry_confirmation_emails
    SET status = 'PROCESSING',
        attempts = attempts + 1,
        claim_token = ?,
        lease_until = ?
    WHERE inquiry_id = ?
      AND attempts < ?
      AND (
        (status = 'PENDING' AND available_at <= ?)
        OR
        (status = 'PROCESSING' AND lease_until <= ?)
      )
    RETURNING inquiry_id, claim_token, attempts
    """,
      (rs, _) -> new Claim(
        rs.getObject("inquiry_id", UUID.class),
        rs.getObject("claim_token", UUID.class),
        rs.getInt("attempts")
      ),
      token,
      Timestamp.from(now.plus(LEASE_DURATION)),
      inquiryId,
      InquiryConfirmationRetryPolicy.MAX_ATTEMPTS,
      Timestamp.from(now),
      Timestamp.from(now)
    ).stream().findFirst();

    if (claim.isEmpty()) {
      failExpiredFinalAttempt(inquiryId, now);
    }

    return claim;
  }

  @Transactional
  public boolean complete(Claim claim, Instant now) {
    Objects.requireNonNull(claim, "Claim is required");
    Objects.requireNonNull(now, "Current time is required");

    return jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET status = 'SENT',
        sent_at = ?,
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = NULL
    WHERE inquiry_id = ?
      AND status = 'PROCESSING'
      AND claim_token = ?
    """,
      Timestamp.from(now),
      claim.inquiryId(),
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

    var nextAttemptAt = InquiryConfirmationRetryPolicy.nextAttemptAt(
      claim.attempts(),
      now
    );

    return jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET status = ?,
        available_at = ?,
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = ?
    WHERE inquiry_id = ?
      AND status = 'PROCESSING'
      AND claim_token = ?
    """,
      nextAttemptAt.isPresent() ? "PENDING" : "FAILED",
      Timestamp.from(nextAttemptAt.orElse(now)),
      errorCode,
      claim.inquiryId(),
      claim.token()
    ) == 1;
  }

  @Transactional(readOnly = true)
  public Optional<Instant> findNextRunAt(UUID inquiryId) {
    Objects.requireNonNull(inquiryId, "Inquiry ID is required");

    return jdbc.query("""
    SELECT CASE
      WHEN status = 'PENDING' THEN available_at
      WHEN status = 'PROCESSING' THEN lease_until
    END AS next_run_at
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
      AND status IN ('PENDING', 'PROCESSING')
    """,
      (rs, _) -> rs.getTimestamp("next_run_at").toInstant(),
      inquiryId
    ).stream().findFirst();
  }

  @Transactional(readOnly = true)
  public List<ScheduledConfirmation> findUnfinishedBatch(
    Optional<ScheduledConfirmation> cursor,
    int limit
  ) {
    Objects.requireNonNull(cursor, "Cursor is required");

    if (limit <= 0) {
      throw new IllegalArgumentException("Limit must be positive");
    }

    return jdbc.query("""
    SELECT inquiry_id, next_run_at
    FROM (
      SELECT inquiry_id,
             COALESCE(lease_until, available_at) AS next_run_at
      FROM inquiry_confirmation_emails
      WHERE status IN ('PENDING', 'PROCESSING')
    ) unfinished
    WHERE (? OR (next_run_at, inquiry_id) > (?, ?))
    ORDER BY next_run_at, inquiry_id
    LIMIT ?
    """,
      (rs, _) -> new ScheduledConfirmation(
        rs.getObject("inquiry_id", UUID.class),
        rs.getTimestamp("next_run_at").toInstant()
      ),
      cursor.isEmpty(),
      cursor.map(ScheduledConfirmation::nextRunAt)
        .map(Timestamp::from)
        .orElse(null),
      cursor.map(ScheduledConfirmation::inquiryId)
        .orElse(null),
      limit
    );
  }

  @Transactional(readOnly = true)
  public List<ScheduledConfirmation> findDueConfirmations(
    Instant now,
    int limit
  ) {
    return findDueConfirmations(now, Optional.empty(), limit);
  }

  @Transactional(readOnly = true)
  public List<ScheduledConfirmation> findDueConfirmations(
    Instant now,
    Optional<ScheduledConfirmation> cursor,
    int limit
  ) {
    Objects.requireNonNull(now, "Current time is required");
    Objects.requireNonNull(cursor, "Cursor is required");

    if (limit <= 0) {
      throw new IllegalArgumentException("Limit must be positive");
    }

    var timestamp = Timestamp.from(now);

    return jdbc.query("""
    SELECT inquiry_id, next_run_at
    FROM (
      SELECT inquiry_id,
             COALESCE(lease_until, available_at) AS next_run_at
      FROM inquiry_confirmation_emails
      WHERE (status = 'PENDING' AND available_at <= ?)
         OR (status = 'PROCESSING' AND lease_until <= ?)
    ) due
    WHERE (? OR (next_run_at, inquiry_id) > (?, ?))
    ORDER BY next_run_at, inquiry_id
    LIMIT ?
    """,
      (rs, _) -> new ScheduledConfirmation(
        rs.getObject("inquiry_id", UUID.class),
        rs.getTimestamp("next_run_at").toInstant()
      ),
      timestamp,
      timestamp,
      cursor.isEmpty(),
      cursor.map(ScheduledConfirmation::nextRunAt)
        .map(Timestamp::from)
        .orElse(null),
      cursor.map(ScheduledConfirmation::inquiryId)
        .orElse(null),
      limit
    );
  }

  private void failExpiredFinalAttempt(UUID inquiryId, Instant now) {
    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET status = 'FAILED',
        claim_token = NULL,
        lease_until = NULL,
        last_error_code = 'LEASE_EXPIRED'
    WHERE inquiry_id = ?
      AND status = 'PROCESSING'
      AND attempts >= ?
      AND lease_until <= ?
    """,
      inquiryId,
      InquiryConfirmationRetryPolicy.MAX_ATTEMPTS,
      Timestamp.from(now)
    );
  }

  public record Claim(
    UUID inquiryId,
    UUID token,
    int attempts
  ) {}

  public record ScheduledConfirmation(
    UUID inquiryId,
    Instant nextRunAt
  ) {}
}
