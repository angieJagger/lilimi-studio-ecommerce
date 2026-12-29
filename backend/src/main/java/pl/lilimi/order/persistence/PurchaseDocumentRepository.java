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
        SELECT order_id, attempts, paid_at, sandbox,
               recipient, subject, document_text, pdf,
               email_base_text, download_expires_at
        FROM purchase_documents
        WHERE status = 'pending'
          AND next_attempt_at <= ?
          AND (
            delivery_claim_until IS NULL
            OR delivery_claim_until <= ?
          )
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
        resultSet.getString("document_text"), resultSet.getBytes("pdf"),
        resultSet.getString("email_base_text"),
        resultSet.getObject(
          "download_expires_at",
          java.time.OffsetDateTime.class
        ) == null
          ? null
          : resultSet.getObject(
          "download_expires_at",
          java.time.OffsetDateTime.class
        ).toInstant()
      ),
      Timestamp.from(now),
      Timestamp.from(now)
    );

    return entries.stream().findFirst();
  }

  public void saveDocument(
    UUID orderId,
    String recipient,
    String subject,
    String text,
    byte[] pdf
  ) {
    saveDocument(
      orderId,
      recipient,
      subject,
      text,
      text,
      pdf,
      null
    );
  }

  public void saveDocument(
    UUID orderId,
    String recipient,
    String subject,
    String baseText,
    String text,
    byte[] pdf,
    Instant downloadExpiresAt
  ) {
    requireUpdated(jdbcTemplate.update("""
      UPDATE purchase_documents
      SET recipient = ?,
          subject = ?,
          email_base_text = ?,
          document_text = ?,
          pdf = ?,
          download_expires_at = ?
      WHERE order_id = ?
        AND pdf IS NULL
        AND status = 'pending'
      """,
      recipient,
      subject,
      baseText,
      text,
      pdf,
      downloadExpiresAt == null
        ? null
        : Timestamp.from(downloadExpiresAt),
      orderId
    ));
  }

  public void refreshDownloadMessage(
    UUID orderId,
    String baseText,
    String text,
    Instant downloadExpiresAt
  ) {
    Objects.requireNonNull(downloadExpiresAt);

    requireUpdated(jdbcTemplate.update("""
      UPDATE purchase_documents
      SET email_base_text = ?,
          document_text = ?,
          download_expires_at = ?
      WHERE order_id = ?
        AND pdf IS NOT NULL
        AND status = 'pending'
      """,
      baseText,
      text,
      Timestamp.from(downloadExpiresAt),
      orderId
    ));
  }

  public boolean lockDeliveryClaim(
    UUID orderId,
    UUID claimId,
    Instant now
  ) {
    Objects.requireNonNull(claimId, "Delivery claim ID is required");
    Objects.requireNonNull(now, "Current time is required");

    var matches = jdbcTemplate.query("""
        SELECT order_id
        FROM purchase_documents
        WHERE order_id = ?
          AND status = 'pending'
          AND delivery_claim_id = ?
          AND delivery_claim_until > ?
        FOR UPDATE
        """,
      (resultSet, rowNumber) ->
        resultSet.getObject("order_id", UUID.class),
      orderId,
      claimId,
      Timestamp.from(now)
    );

    return !matches.isEmpty();
  }

  public void claimDelivery(
    UUID orderId,
    UUID claimId,
    Instant now,
    Instant claimUntil
  ) {
    Objects.requireNonNull(claimId, "Delivery claim ID is required");
    Objects.requireNonNull(now, "Current time is required");
    Objects.requireNonNull(claimUntil, "Delivery claim expiry is required");

    if (!claimUntil.isAfter(now)) {
      throw new IllegalArgumentException(
        "Delivery claim expiry must be in the future"
      );
    }

    requireUpdated(jdbcTemplate.update("""
        UPDATE purchase_documents
        SET delivery_claim_id = ?,
            delivery_claim_until = ?
        WHERE order_id = ?
          AND status = 'pending'
          AND (
            delivery_claim_until IS NULL
            OR delivery_claim_until <= ?
          )
        """,
      claimId,
      Timestamp.from(claimUntil),
      orderId,
      Timestamp.from(now)
    ));
  }

  public void renewDeliveryClaim(
    UUID orderId,
    UUID claimId,
    Instant now,
    Instant claimUntil
  ) {
    Objects.requireNonNull(claimId, "Delivery claim ID is required");
    Objects.requireNonNull(now, "Current time is required");
    Objects.requireNonNull(claimUntil, "Delivery claim expiry is required");

    if (!claimUntil.isAfter(now)) {
      throw new IllegalArgumentException(
        "Delivery claim expiry must be in the future"
      );
    }

    requireUpdated(jdbcTemplate.update("""
        UPDATE purchase_documents
        SET delivery_claim_until = ?
        WHERE order_id = ?
          AND status = 'pending'
          AND delivery_claim_id = ?
        """,
      Timestamp.from(claimUntil),
      orderId,
      claimId
    ));
  }

  public boolean markDeliverySent(
    UUID orderId,
    UUID claimId,
    Instant sentAt
  ) {
    Objects.requireNonNull(claimId, "Delivery claim ID is required");
    Objects.requireNonNull(sentAt, "Delivery timestamp is required");

    int updated = jdbcTemplate.update("""
        UPDATE purchase_documents
        SET status = 'sent',
            attempts = attempts + 1,
            sent_at = ?,
            last_error_code = NULL,
            delivery_claim_id = NULL,
            delivery_claim_until = NULL
        WHERE order_id = ?
          AND status = 'pending'
          AND delivery_claim_id = ?
        """,
      Timestamp.from(sentAt),
      orderId,
      claimId
    );

    return updated == 1;
  }

  public boolean recordDeliveryFailure(
    UUID orderId,
    UUID claimId,
    boolean retry,
    Instant nextAttemptAt,
    String errorCode
  ) {
    Objects.requireNonNull(claimId, "Delivery claim ID is required");
    Objects.requireNonNull(nextAttemptAt, "Next attempt time is required");
    Objects.requireNonNull(errorCode, "Delivery error code is required");

    int updated = jdbcTemplate.update("""
        UPDATE purchase_documents
        SET status = ?,
            attempts = attempts + 1,
            next_attempt_at = ?,
            sent_at = NULL,
            last_error_code = ?,
            delivery_claim_id = NULL,
            delivery_claim_until = NULL
        WHERE order_id = ?
          AND status = 'pending'
          AND delivery_claim_id = ?
        """,
      retry ? "pending" : "failed",
      Timestamp.from(nextAttemptAt),
      errorCode,
      orderId,
      claimId
    );

    return updated == 1;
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
    int attempts,
    Instant paidAt,
    boolean sandbox,
    String recipient,
    String subject,
    String text,
    byte[] pdf,
    String baseText,
    Instant downloadExpiresAt
  ) {
  }
}
