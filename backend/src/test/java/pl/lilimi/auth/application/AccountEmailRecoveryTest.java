package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.ScheduledEmail;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountEmailRecoveryTest {

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final int BATCH_SIZE = 2;

  @Mock
  private AccountEmailRepository queue;

  @Mock
  private AccountEmailListener listener;

  @Mock
  private Clock clock;

  private AccountEmailRecovery recovery;

  @BeforeEach
  void setUp() {
    recovery = new AccountEmailRecovery(
      queue,
      listener,
      clock,
      BATCH_SIZE
    );
  }

  @Test
  void shouldSkipEmptyQueue() {
    when(clock.instant()).thenReturn(NOW);

    when(queue.findDueEmails(
      NOW, Optional.empty(), BATCH_SIZE
    )).thenReturn(List.of());

    recovery.recoverDueEmails();

    verify(queue).findDueEmails(
      NOW, Optional.empty(), BATCH_SIZE
    );

    verifyNoInteractions(listener);
  }

  @Test
  void shouldPreserveCutoffAcrossBatchesAndResetCursor() {
    var first = scheduledEmail(NOW.minusSeconds(30));
    var second = scheduledEmail(NOW.minusSeconds(20));
    var third = scheduledEmail(NOW.minusSeconds(10));

    var nextCycle = NOW.plusSeconds(60);

    when(clock.instant()).thenReturn(NOW, nextCycle);

    when(queue.findDueEmails(
      NOW, Optional.empty(), BATCH_SIZE
    )).thenReturn(List.of(first, second));

    when(queue.findDueEmails(
      NOW, Optional.of(second), BATCH_SIZE
    )).thenReturn(List.of(third));

    when(queue.findDueEmails(
      nextCycle, Optional.empty(), BATCH_SIZE
    )).thenReturn(List.of());

    recovery.recoverDueEmails();
    recovery.recoverDueEmails();
    recovery.recoverDueEmails();

    var order = inOrder(queue, listener);

    order.verify(queue).findDueEmails(
      NOW, Optional.empty(), BATCH_SIZE
    );

    order.verify(listener).submit(first.id());
    order.verify(listener).submit(second.id());

    order.verify(queue).findDueEmails(
      NOW, Optional.of(second), BATCH_SIZE
    );

    order.verify(listener).submit(third.id());

    order.verify(queue).findDueEmails(
      nextCycle, Optional.empty(), BATCH_SIZE
    );

    verify(clock, times(2)).instant();
  }

  @ParameterizedTest
  @MethodSource("databaseFailures")
  void shouldPreserveCursorAfterDatabaseFailure(
    RuntimeException failure
  ) {
    var first = scheduledEmail(NOW.minusSeconds(30));
    var second = scheduledEmail(NOW.minusSeconds(20));
    var third = scheduledEmail(NOW.minusSeconds(10));

    when(clock.instant()).thenReturn(NOW);

    when(queue.findDueEmails(
      NOW, Optional.empty(), BATCH_SIZE
    )).thenReturn(List.of(first, second));

    when(queue.findDueEmails(
      NOW, Optional.of(second), BATCH_SIZE
    ))
      .thenThrow(failure)
      .thenReturn(List.of(third));

    recovery.recoverDueEmails();

    assertThatCode(recovery::recoverDueEmails)
      .doesNotThrowAnyException();

    recovery.recoverDueEmails();

    verify(queue, times(2)).findDueEmails(
      NOW, Optional.of(second), BATCH_SIZE
    );

    verify(listener).submit(first.id());
    verify(listener).submit(second.id());
    verify(listener).submit(third.id());

    verify(clock).instant();
  }

  @Test
  void shouldResubmitRejectedEmailDuringNextRecoveryCycle() {
    var email = scheduledEmail(NOW.minusSeconds(10));
    var nextCycle = NOW.plusSeconds(30);

    when(clock.instant()).thenReturn(NOW, nextCycle);

    when(queue.findDueEmails(
      NOW, Optional.empty(), BATCH_SIZE
    )).thenReturn(List.of(email));

    when(queue.findDueEmails(
      nextCycle, Optional.empty(), BATCH_SIZE
    )).thenReturn(List.of(email));

    when(listener.submit(email.id()))
      .thenReturn(false, true);

    recovery.recoverDueEmails();
    recovery.recoverDueEmails();

    verify(listener, times(2)).submit(email.id());
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void shouldRejectInvalidBatchSize(int batchSize) {
    assertThatThrownBy(() ->
      new AccountEmailRecovery(
        queue,
        listener,
        clock,
        batchSize
      )
    )
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("Recovery batch size must be positive");
  }

  private static Stream<RuntimeException> databaseFailures() {
    return Stream.of(
      new DataAccessResourceFailureException(
        "Database unavailable"
      ),
      new CannotCreateTransactionException(
        "Transaction unavailable"
      )
    );
  }

  private ScheduledEmail scheduledEmail(Instant nextRunAt) {
    return new ScheduledEmail(UUID.randomUUID(), nextRunAt);
  }
}
