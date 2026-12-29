package pl.lilimi.security.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

@Repository
public class RateLimitRepository {

  private final JdbcTemplate jdbc;

  public record Reservation(
    Instant windowExpiry,
    long retryAfterSeconds
  ) {
    public boolean accepted() {
      return retryAfterSeconds == 0;
    }
  }

  public RateLimitRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public long reserve(
    String key,
    int limit,
    Instant now,
    Instant expiry
  ) {
    return reserveWithDetails(key, limit, now, expiry)
      .retryAfterSeconds();
  }

  @Transactional
  public Reservation reserveWithDetails(
    String key,
    int limit,
    Instant now,
    Instant expiry
  ) {
    // Concurrent requests cannot consume more than the available budget.
    // Rejected requests do not extend the window.
    var accepted = jdbc.query("""
      INSERT INTO request_rate_limits (
        bucket_key, attempt_count, expires_at
      )
      VALUES (?, 1, ?)
      ON CONFLICT (bucket_key) DO UPDATE SET
        attempt_count = CASE
          WHEN request_rate_limits.expires_at <= ?
          THEN 1
          ELSE request_rate_limits.attempt_count + 1
        END,
        expires_at = CASE
          WHEN request_rate_limits.expires_at <= ?
          THEN EXCLUDED.expires_at
          ELSE request_rate_limits.expires_at
        END
      WHERE request_rate_limits.expires_at <= ?
         OR request_rate_limits.attempt_count < ?
      RETURNING expires_at
      """,
      (rs, row) -> rs.getTimestamp(1).toInstant(),
      key,
      Timestamp.from(expiry),
      Timestamp.from(now),
      Timestamp.from(now),
      Timestamp.from(now),
      limit
    );

    if (!accepted.isEmpty()) {
      return new Reservation(accepted.getFirst(), 0);
    }

    Instant retryAt = jdbc.queryForObject(
      """
      SELECT expires_at
      FROM request_rate_limits
      WHERE bucket_key = ?
      """,
      (rs, row) -> rs.getTimestamp(1).toInstant(),
      key
    );

    long remainingMillis = Duration.between(now, retryAt).toMillis();
    long retryAfterSeconds = Math.max(1, (remainingMillis + 999) / 1000);

    return new Reservation(retryAt, retryAfterSeconds);
  }

  @Transactional
  public void release(String key, Instant windowExpiry) {
    var expiry = Timestamp.from(windowExpiry);

    var attempts = jdbc.query(
      """
      SELECT attempt_count
      FROM request_rate_limits
      WHERE bucket_key = ?
        AND expires_at = ?
      FOR UPDATE
      """,
      (rs, row) -> rs.getInt(1),
      key,
      expiry
    );

    if (attempts.isEmpty()) {
      return;
    }

    if (attempts.getFirst() == 1) {
      jdbc.update(
        """
        DELETE FROM request_rate_limits
        WHERE bucket_key = ?
          AND expires_at = ?
        """,
        key,
        expiry
      );
      return;
    }

    jdbc.update(
      """
      UPDATE request_rate_limits
      SET attempt_count = attempt_count - 1
      WHERE bucket_key = ?
        AND expires_at = ?
      """,
      key,
      expiry
    );
  }

  public int deleteExpiredBefore(Instant cutoff) {
    return jdbc.update(
      "DELETE FROM request_rate_limits WHERE expires_at < ?",
      Timestamp.from(cutoff)
    );
  }
}
