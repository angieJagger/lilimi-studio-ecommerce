package pl.lilimi.inquiry.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository.ScheduledConfirmation;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class InquiryConfirmationEmailRepositoryTest {

  @Autowired
  private InquiryConfirmationEmailRepository queue;

  @Autowired
  private ProjectInquiryRepository inquiries;

  @Autowired
  private JdbcTemplate jdbc;

  @Test
  void shouldEnqueueConfirmationWithInitialState() {
    var inquiryId = createInquiry();

    assertThat(queue.enqueue(inquiryId)).isTrue();

    var entry = jdbc.queryForMap("""
      SELECT status, attempts, available_at,
             sent_at, claim_token, lease_until, last_error_code
      FROM inquiry_confirmation_emails
      WHERE inquiry_id = ?
      """, inquiryId);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(0);
    assertThat(entry.get("available_at")).isNotNull();
    assertThat(entry.get("sent_at")).isNull();
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isNull();
  }

  @Test
  void shouldPreventDuplicateConfirmations() {
    var inquiryId = createInquiry();

    assertThat(queue.enqueue(inquiryId)).isTrue();
    assertThat(queue.enqueue(inquiryId)).isFalse();

    assertThat(jdbc.queryForObject("""
      SELECT COUNT(*)
      FROM inquiry_confirmation_emails
      WHERE inquiry_id = ?
      """, Long.class, inquiryId))
      .isEqualTo(1L);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void shouldRequireExistingTransaction() {
    var inquiryId = UUID.randomUUID();

    assertThatThrownBy(() -> queue.enqueue(inquiryId))
      .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void shouldClaimPendingConfirmation() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThat(claim.inquiryId()).isEqualTo(inquiryId);
    assertThat(claim.token()).isNotNull();
    assertThat(claim.attempts()).isEqualTo(1);
  }

  @Test
  void shouldNotClaimConfirmationWithActiveLease() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS);

    queue.claim(inquiryId, now).orElseThrow();

    assertThat(queue.findNextRunAt(inquiryId))
      .contains(now.plusSeconds(120));
    assertThat(queue.claim(inquiryId, now.plusSeconds(119)))
      .isEmpty();
  }

  @Test
  void shouldReclaimConfirmationWhenLeaseExpires() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);

    var first = queue.claim(inquiryId, now).orElseThrow();
    var second = queue.claim(inquiryId, now.plusSeconds(120))
      .orElseThrow();

    assertThat(second.inquiryId()).isEqualTo(inquiryId);
    assertThat(second.token()).isNotEqualTo(first.token());
    assertThat(second.attempts()).isEqualTo(2);
  }

  @Test
  void shouldNotClaimConfirmationBeforeAvailableAt() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now();

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id = ?
    """,
      Timestamp.from(now.plusSeconds(300)),
      inquiryId
    );

    assertThat(queue.claim(inquiryId, now)).isEmpty();
  }

  @Test
  void shouldCompleteClaimedConfirmation() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThat(queue.complete(claim, now.plusSeconds(5))).isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, sent_at, claim_token, lease_until, last_error_code
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, inquiryId);

    assertThat(entry.get("status")).isEqualTo("SENT");
    assertThat(entry.get("sent_at")).isNotNull();
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isNull();
    assertThat(queue.findNextRunAt(inquiryId)).isEmpty();
  }

  @Test
  void shouldRejectCompletionWithStaleToken() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);

    var first = queue.claim(inquiryId, now).orElseThrow();
    var second = queue.claim(inquiryId, now.plusSeconds(120))
      .orElseThrow();

    assertThat(queue.complete(first, now.plusSeconds(121))).isFalse();
    assertThat(queue.complete(second, now.plusSeconds(122))).isTrue();
  }

  @Test
  void shouldPreventCompletingOrClaimingSentConfirmationAgain() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThat(queue.complete(claim, now.plusSeconds(5))).isTrue();
    assertThat(queue.complete(claim, now.plusSeconds(10))).isFalse();
    assertThat(queue.claim(inquiryId, now.plusSeconds(300))).isEmpty();
  }

  @Test
  void shouldScheduleRetryAfterFailure() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThat(queue.recordFailure(claim, now, "SMTP_UNAVAILABLE"))
      .isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until, last_error_code
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, inquiryId);

    assertThat(entry.get("status")).isEqualTo("PENDING");
    assertThat(entry.get("attempts")).isEqualTo(1);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isEqualTo("SMTP_UNAVAILABLE");

    assertThat(queue.findNextRunAt(inquiryId)).contains(now.plusSeconds(60));
    assertThat(queue.claim(inquiryId, now.plusSeconds(59))).isEmpty();
    assertThat(queue.claim(inquiryId, now.plusSeconds(60))).isPresent();
  }

  @Test
  void shouldMarkConfirmationAsFailedAfterFinalAttempt() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET attempts = 4
    WHERE inquiry_id = ?
    """, inquiryId);

    var now = Instant.now().plusSeconds(1);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThat(claim.attempts()).isEqualTo(5);

    assertThat(queue.recordFailure(claim, now, "SMTP_UNAVAILABLE"))
      .isTrue();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until, last_error_code
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, inquiryId);

    assertThat(entry.get("status")).isEqualTo("FAILED");
    assertThat(entry.get("attempts")).isEqualTo(5);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isEqualTo("SMTP_UNAVAILABLE");
    assertThat(queue.claim(inquiryId, now.plusSeconds(7200))).isEmpty();
    assertThat(queue.findNextRunAt(inquiryId)).isEmpty();
  }

  @Test
  void shouldFailExpiredFinalAttemptWithoutClaimingAgain() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET attempts = 4
    WHERE inquiry_id = ?
    """, inquiryId);

    var now = Instant.now().plusSeconds(1);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThat(claim.attempts()).isEqualTo(5);

    assertThat(queue.claim(inquiryId, now.plusSeconds(119))).isEmpty();

    assertThat(jdbc.queryForObject("""
    SELECT status
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, String.class, inquiryId))
      .isEqualTo("PROCESSING");

    assertThat(queue.claim(inquiryId, now.plusSeconds(120))).isEmpty();

    var entry = jdbc.queryForMap("""
    SELECT status, attempts, claim_token, lease_until, last_error_code
    FROM inquiry_confirmation_emails
    WHERE inquiry_id = ?
    """, inquiryId);

    assertThat(entry.get("status")).isEqualTo("FAILED");
    assertThat(entry.get("attempts")).isEqualTo(5);
    assertThat(entry.get("claim_token")).isNull();
    assertThat(entry.get("lease_until")).isNull();
    assertThat(entry.get("last_error_code")).isEqualTo("LEASE_EXPIRED");
  }

  @Test
  void shouldRejectFailureWithStaleToken() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);

    var first = queue.claim(inquiryId, now).orElseThrow();
    var second = queue.claim(inquiryId, now.plusSeconds(120))
      .orElseThrow();

    assertThat(queue.recordFailure(
      first, now.plusSeconds(121), "SMTP_UNAVAILABLE"
    )).isFalse();

    assertThat(queue.complete(second, now.plusSeconds(122))).isTrue();
  }

  @Test
  void shouldRejectInvalidErrorCode() {
    var inquiryId = createInquiry();
    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1);
    var claim = queue.claim(inquiryId, now).orElseThrow();

    assertThatThrownBy(() ->
      queue.recordFailure(claim, now, "Failed to send to anna@example.com")
    ).isInstanceOf(InvalidDataAccessApiUsageException.class)
      .hasRootCauseInstanceOf(IllegalArgumentException.class)
      .hasRootCauseMessage("Invalid email error code");
  }

  @Test
  void shouldReturnEmptyNextRunForMissingConfirmation() {
    assertThat(queue.findNextRunAt(UUID.randomUUID())).isEmpty();
  }

  @Test
  void shouldFindUnfinishedConfirmationsOrderedByNextRunTime() {
    var pendingId = createInquiry();
    var processingId = createInquiry();

    queue.enqueue(pendingId);
    queue.enqueue(processingId);

    var now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS);
    var availableAt = now.plusSeconds(300);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id = ?
    """, Timestamp.from(availableAt), pendingId);

    queue.claim(processingId, now).orElseThrow();

    var confirmations = findAllUnfinishedConfirmations();

    assertThat(confirmations)
      .filteredOn(confirmation ->
        confirmation.inquiryId().equals(pendingId)
          || confirmation.inquiryId().equals(processingId)
      )
      .containsExactly(
        new ScheduledConfirmation(processingId, now.plusSeconds(120)),
        new ScheduledConfirmation(pendingId, availableAt)
      );
  }

  @Test
  void shouldExcludeSentAndFailedConfirmationsFromRecovery() {
    var sentId = createInquiry();
    var failedId = createInquiry();

    queue.enqueue(sentId);
    queue.enqueue(failedId);

    var now = Instant.now().plusSeconds(1);

    var sentClaim = queue.claim(sentId, now).orElseThrow();

    assertThat(queue.complete(sentClaim, now)).isTrue();

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET status = 'FAILED',
        attempts = 5,
        last_error_code = 'SMTP_UNAVAILABLE'
    WHERE inquiry_id = ?
    """, failedId);

    assertThat(findAllUnfinishedConfirmations())
      .extracting(ScheduledConfirmation::inquiryId)
      .doesNotContain(sentId, failedId);
  }

  @Test
  void shouldFindOnlyDueConfirmations() {
    var dueId = createInquiry();
    var futureId = createInquiry();

    queue.enqueue(dueId);
    queue.enqueue(futureId);

    var now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id = ?
    """, Timestamp.from(now.plusSeconds(300)), futureId);

    assertThat(queue.findDueConfirmations(now, 100))
      .extracting(ScheduledConfirmation::inquiryId)
      .contains(dueId)
      .doesNotContain(futureId);
  }

  @Test
  void shouldFindProcessingConfirmationOnlyAfterLeaseExpires() {
    var inquiryId = createInquiry();

    queue.enqueue(inquiryId);

    var now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MICROS);

    queue.claim(inquiryId, now).orElseThrow();

    assertThat(queue.findDueConfirmations(now.plusSeconds(119), 100))
      .extracting(ScheduledConfirmation::inquiryId)
      .doesNotContain(inquiryId);

    assertThat(queue.findDueConfirmations(now.plusSeconds(120), 100))
      .extracting(ScheduledConfirmation::inquiryId)
      .contains(inquiryId);
  }

  @Test
  void shouldLimitDueConfirmationsAndReturnOldestFirst() {
    var oldestId = createInquiry();
    var newestId = createInquiry();

    queue.enqueue(oldestId);
    queue.enqueue(newestId);

    var now = Instant.parse("2025-01-01T12:00:00Z");
    var oldestTime = now.minusSeconds(600);
    var newestTime = now.minusSeconds(60);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id = ?
    """, Timestamp.from(oldestTime), oldestId);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id = ?
    """, Timestamp.from(newestTime), newestId);

    assertThat(queue.findDueConfirmations(now, 1))
      .containsExactly(new ScheduledConfirmation(oldestId, oldestTime));
  }

  @Test
  void shouldRejectZeroBatchLimit() {
    assertThatThrownBy(() -> queue.findDueConfirmations(Instant.now(), 0))
      .isInstanceOf(InvalidDataAccessApiUsageException.class)
      .hasRootCauseInstanceOf(IllegalArgumentException.class)
      .hasRootCauseMessage("Limit must be positive");
  }

  @Test
  void shouldRejectNegativeBatchLimit() {
    assertThatThrownBy(() -> queue.findDueConfirmations(Instant.now(), -1))
      .isInstanceOf(InvalidDataAccessApiUsageException.class)
      .hasRootCauseInstanceOf(IllegalArgumentException.class)
      .hasRootCauseMessage("Limit must be positive");
  }

  @Test
  void shouldPaginateConfirmationsWithoutSkippingIdenticalRunTimes() {
    var firstId = createInquiry();
    var secondId = createInquiry();
    var thirdId = createInquiry();

    queue.enqueue(firstId);
    queue.enqueue(secondId);
    queue.enqueue(thirdId);

    var availableAt = Instant.parse("2025-01-01T10:00:00Z");

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id IN (?, ?, ?)
    """,
      Timestamp.from(availableAt),
      firstId,
      secondId,
      thirdId
    );

    var firstBatch = queue.findUnfinishedBatch(Optional.empty(), 2);

    assertThat(firstBatch).hasSize(2);

    var secondBatch = queue.findUnfinishedBatch(
      Optional.of(firstBatch.getLast()),
      1
    );

    assertThat(secondBatch).hasSize(1);

    assertThat(firstBatch)
      .doesNotContain(secondBatch.getFirst());

    assertThat(
      List.of(
        firstBatch.getFirst().inquiryId(),
        firstBatch.getLast().inquiryId(),
        secondBatch.getFirst().inquiryId()
      )
    ).containsExactlyInAnyOrder(firstId, secondId, thirdId);
  }

  @Test
  void shouldPaginateDueConfirmationsWithoutSkippingPendingMessages() {
    var firstId = createInquiry();
    var secondId = createInquiry();
    var futureId = createInquiry();

    queue.enqueue(firstId);
    queue.enqueue(secondId);
    queue.enqueue(futureId);

    var now = Instant.parse("2025-01-01T12:00:00Z");
    var availableAt = now.minusSeconds(60);

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id IN (?, ?)
    """,
      Timestamp.from(availableAt),
      firstId,
      secondId
    );

    jdbc.update("""
    UPDATE inquiry_confirmation_emails
    SET available_at = ?
    WHERE inquiry_id = ?
    """,
      Timestamp.from(now.plusSeconds(300)),
      futureId
    );

    var firstBatch = queue.findDueConfirmations(now, 1);

    assertThat(firstBatch).hasSize(1);

    var secondBatch = queue.findDueConfirmations(
      now,
      Optional.of(firstBatch.getLast()),
      2
    );

    assertThat(secondBatch).hasSize(1);

    assertThat(List.of(
      firstBatch.getFirst().inquiryId(),
      secondBatch.getFirst().inquiryId()
    )).containsExactlyInAnyOrder(firstId, secondId);
  }

  private List<ScheduledConfirmation> findAllUnfinishedConfirmations() {
    var count = jdbc.queryForObject("""
    SELECT COUNT(*)
    FROM inquiry_confirmation_emails
    """, Integer.class);

    return queue.findUnfinishedBatch(
      Optional.empty(),
      Math.max(1, count)
    );
  }

  private UUID createInquiry() {
    return inquiries.saveAndFlush(
      new ProjectInquiry(
        "pl",
        "Anna Kowalska",
        "anna@example.com",
        "website",
        "Potrzebuję strony internetowej dla mojej firmy.",
        null,
        null
      )
    ).getId();
  }
}
