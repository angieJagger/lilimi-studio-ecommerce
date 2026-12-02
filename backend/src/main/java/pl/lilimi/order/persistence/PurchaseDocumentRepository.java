package pl.lilimi.order.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class PurchaseDocumentRepository {

  private final JdbcTemplate jdbcTemplate;

  public PurchaseDocumentRepository(
    JdbcTemplate jdbcTemplate
  ) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public void enqueue(UUID orderId, Instant paidAt, boolean sandbox) {
    Objects.requireNonNull(orderId, "Order ID is required");

    jdbcTemplate.update("""
        INSERT INTO purchase_documents (order_id, paid_at, sandbox)
        VALUES (?, ?, ?)
        ON CONFLICT (order_id) DO NOTHING
        """,
      orderId, Timestamp.from(paidAt), sandbox
    );
  }

  public Optional<PendingDocument> lockNext(Instant now) {
    var entries = jdbcTemplate.query("""
        SELECT order_id, attempts, paid_at, sandbox, recipient, subject, document_text, pdf
        FROM purchase_documents
        WHERE status = 'pending'
          AND next_attempt_at <= ?
        ORDER BY next_attempt_at, created_at, order_id
        LIMIT 1
        FOR UPDATE SKIP LOCKED
        """,
      (resultSet, rowNumber) -> new PendingDocument(
        resultSet.getObject("order_id", UUID.class),
        resultSet.getInt("attempts"),
        resultSet.getTimestamp("paid_at").toInstant(),
        resultSet.getBoolean("sandbox"),
        resultSet.getString("recipient"), resultSet.getString("subject"),
        resultSet.getString("document_text"), resultSet.getBytes("pdf")
      ),
      Timestamp.from(now)
    );

    return entries.stream().findFirst();
  }

  public void saveDocument(UUID orderId, String recipient, String subject, String text, byte[] pdf) {
    requireUpdated(jdbcTemplate.update("""
      UPDATE purchase_documents SET recipient = ?, subject = ?, document_text = ?, pdf = ?
      WHERE order_id = ? AND pdf IS NULL AND status = 'pending'
      """, recipient, subject, text, pdf, orderId));
  }

  public void markSent(UUID orderId, Instant sentAt) {
    int updated = jdbcTemplate.update("""
        UPDATE purchase_documents
        SET status = 'sent',
            attempts = attempts + 1,
            sent_at = ?,
            last_error_code = NULL
        WHERE order_id = ?
          AND status = 'pending'
        """,
      Timestamp.from(sentAt),
      orderId
    );

    requireUpdated(updated);
  }

  public void recordFailure(
    UUID orderId,
    boolean retry,
    Instant nextAttemptAt,
    String errorCode
  ) {
    int updated = jdbcTemplate.update("""
        UPDATE purchase_documents
        SET status = ?,
            attempts = attempts + 1,
            next_attempt_at = ?,
            sent_at = NULL,
            last_error_code = ?
        WHERE order_id = ?
          AND status = 'pending'
        """,
      retry ? "pending" : "failed",
      Timestamp.from(nextAttemptAt),
      errorCode,
      orderId
    );

    requireUpdated(updated);
  }

  private static void requireUpdated(int updated) {
    if (updated != 1) {
      throw new IllegalStateException(
        "Could not update purchase document queue entry"
      );
    }
  }

  public record PendingDocument(
    UUID orderId,
    int attempts, Instant paidAt, boolean sandbox,
    String recipient, String subject, String text, byte[] pdf
  ) {
  }
}
