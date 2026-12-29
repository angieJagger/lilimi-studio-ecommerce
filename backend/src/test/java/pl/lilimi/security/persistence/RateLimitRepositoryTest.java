package pl.lilimi.security.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class RateLimitRepositoryTest {

  private static final String KEY = "a".repeat(64);
  private static final String OTHER_KEY = "b".repeat(64);
  private static final Instant NOW =
    Instant.parse("2026-10-25T12:00:00Z");
  private static final Instant EXPIRY = NOW.plusSeconds(300);

  @Autowired
  private RateLimitRepository repository;

  @Autowired
  private JdbcTemplate jdbc;

  @Test
  void shouldReleaseOneAttemptWithoutRemovingRemainingAttempts() {
    reserve(KEY);
    reserve(KEY);
    reserve(KEY);

    repository.release(KEY, EXPIRY);

    assertThat(attempts(KEY)).containsExactly(2);
  }

  @Test
  void shouldDeleteBucketWhenLastAttemptIsReleased() {
    reserve(KEY);

    repository.release(KEY, EXPIRY);

    assertThat(attempts(KEY)).isEmpty();
  }

  @Test
  void shouldIgnoreReleaseForMissingBucket() {
    repository.release(KEY, EXPIRY);

    assertThat(attempts(KEY)).isEmpty();
  }

  @Test
  void shouldNotReleaseAttemptFromNewWindow() {
    reserve(KEY);

    Instant nextExpiry = EXPIRY.plusSeconds(300);

    assertThat(repository.reserve(KEY, 5, EXPIRY, nextExpiry))
      .isZero();

    repository.release(KEY, EXPIRY);

    assertThat(attempts(KEY)).containsExactly(1);
  }

  @Test
  void shouldNotAffectOtherBuckets() {
    reserve(KEY);
    reserve(OTHER_KEY);

    repository.release(KEY, EXPIRY);

    assertThat(attempts(KEY)).isEmpty();
    assertThat(attempts(OTHER_KEY)).containsExactly(1);
  }

  @Test
  void shouldAllowAnotherReservationAfterRelease() {
    assertThat(repository.reserve(KEY, 1, NOW, EXPIRY))
      .isZero();

    assertThat(repository.reserve(KEY, 1, NOW, EXPIRY))
      .isEqualTo(300);

    repository.release(KEY, EXPIRY);

    assertThat(repository.reserve(KEY, 1, NOW, EXPIRY))
      .isZero();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void shouldReleaseConcurrentReservationsWithoutLosingUpdates()
    throws Exception {

    String key = UUID.randomUUID()
      .toString()
      .replace("-", "")
      .repeat(2);

    try {
      reserve(key);
      reserve(key);
      reserve(key);

      var barrier = new CyclicBarrier(2);

      Callable<Void> release = () -> {
        barrier.await(10, TimeUnit.SECONDS);
        repository.release(key, EXPIRY);
        return null;
      };

      try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
        var first = executor.submit(release);
        var second = executor.submit(release);

        first.get(20, TimeUnit.SECONDS);
        second.get(20, TimeUnit.SECONDS);
      }

      assertThat(attempts(key)).containsExactly(1);
    } finally {
      jdbc.update(
        "DELETE FROM request_rate_limits WHERE bucket_key = ?",
        key
      );
    }
  }

  @Test
  void shouldReturnOriginalWindowExpiryForSubsequentReservations() {
    var first = repository.reserveWithDetails(
      KEY, 5, NOW, EXPIRY
    );

    var second = repository.reserveWithDetails(
      KEY, 5, NOW.plusSeconds(120), EXPIRY.plusSeconds(120)
    );

    assertThat(first.accepted()).isTrue();
    assertThat(first.retryAfterSeconds()).isZero();
    assertThat(first.windowExpiry()).isEqualTo(EXPIRY);

    assertThat(second.accepted()).isTrue();
    assertThat(second.retryAfterSeconds()).isZero();
    assertThat(second.windowExpiry()).isEqualTo(EXPIRY);
    assertThat(attempts(KEY)).containsExactly(2);
  }

  @Test
  void shouldReturnRemainingRetryDelayWithoutExtendingWindow() {
    var first = repository.reserveWithDetails(
      KEY, 1, NOW, EXPIRY
    );

    var rejected = repository.reserveWithDetails(
      KEY, 1, NOW.plusSeconds(120), EXPIRY.plusSeconds(120)
    );

    assertThat(first.accepted()).isTrue();
    assertThat(rejected.accepted()).isFalse();
    assertThat(rejected.retryAfterSeconds()).isEqualTo(180);
    assertThat(rejected.windowExpiry()).isEqualTo(EXPIRY);
    assertThat(attempts(KEY)).containsExactly(1);
  }

  @Test
  void shouldReturnNewWindowExpiryAtExpirationBoundary() {
    var first = repository.reserveWithDetails(
      KEY, 1, NOW, EXPIRY
    );

    Instant nextExpiry = EXPIRY.plusSeconds(300);

    var next = repository.reserveWithDetails(
      KEY, 1, EXPIRY, nextExpiry
    );

    assertThat(first.accepted()).isTrue();
    assertThat(next.accepted()).isTrue();
    assertThat(next.retryAfterSeconds()).isZero();
    assertThat(next.windowExpiry()).isEqualTo(nextExpiry);
    assertThat(attempts(KEY)).containsExactly(1);
  }

  private void reserve(String key) {
    assertThat(repository.reserve(key, 5, NOW, EXPIRY))
      .isZero();
  }

  private List<Integer> attempts(String key) {
    return jdbc.queryForList(
      """
      SELECT attempt_count
      FROM request_rate_limits
      WHERE bucket_key = ?
      """,
      Integer.class,
      key
    );
  }
}
