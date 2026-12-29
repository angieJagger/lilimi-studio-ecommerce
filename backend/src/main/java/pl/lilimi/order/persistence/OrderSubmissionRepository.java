package pl.lilimi.order.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class OrderSubmissionRepository {

  private final JdbcTemplate jdbcTemplate;

  public OrderSubmissionRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public void reserve(
    UUID idempotencyKey,
    String requestHash,
    int hashVersion,
    UUID guestOwner
  ) {
    jdbcTemplate.update("""
          INSERT INTO order_submissions (
              idempotency_key,
              request_hash,
              hash_version,
              guest_owner
          )
          VALUES (?, ?, ?, ?)
          ON CONFLICT (idempotency_key) DO NOTHING
          """,
      idempotencyKey,
      requestHash,
      hashVersion,
      guestOwner
    );
  }

  public OrderSubmission lock(UUID idempotencyKey) {
    return jdbcTemplate.queryForObject("""
          SELECT idempotency_key,
                 request_hash,
                 hash_version,
                 order_id,
                 guest_owner
          FROM order_submissions
          WHERE idempotency_key = ?
          FOR UPDATE
          """,
      (resultSet, rowNumber) -> new OrderSubmission(
        resultSet.getObject("idempotency_key", UUID.class),
        resultSet.getString("request_hash"),
        resultSet.getInt("hash_version"),
        resultSet.getObject("order_id", UUID.class),
        resultSet.getObject("guest_owner", UUID.class)
      ),
      idempotencyKey
    );
  }

  @Transactional(readOnly = true)
  public boolean belongsToGuest(UUID orderId, UUID guestOwner) {
    return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
      """
      SELECT EXISTS (
          SELECT 1
          FROM order_submissions
          WHERE order_id = ?
            AND guest_owner = ?
      )
      """,
      Boolean.class,
      orderId,
      guestOwner
    ));
  }

  public void attachOrder(UUID idempotencyKey, UUID orderId) {
    int updated = jdbcTemplate.update("""
            UPDATE order_submissions
            SET order_id = ?
            WHERE idempotency_key = ?
              AND order_id IS NULL
            """,
      orderId,
      idempotencyKey
    );

    if (updated != 1) {
      throw new IllegalStateException(
        "Could not attach order to submission"
      );
    }
  }
}
