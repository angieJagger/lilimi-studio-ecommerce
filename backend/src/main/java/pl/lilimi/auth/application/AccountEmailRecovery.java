package pl.lilimi.auth.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.ScheduledEmail;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public class AccountEmailRecovery {

  private static final Logger log =
    LoggerFactory.getLogger(AccountEmailRecovery.class);

  private final AccountEmailRepository queue;
  private final AccountEmailListener listener;
  private final Clock clock;
  private final int batchSize;

  private Optional<RecoveryCursor> cursor = Optional.empty();

  public AccountEmailRecovery(
    AccountEmailRepository queue,
    AccountEmailListener listener,
    Clock clock,
    int batchSize
  ) {
    this.queue = Objects.requireNonNull(queue);
    this.listener = Objects.requireNonNull(listener);
    this.clock = Objects.requireNonNull(clock);

    if (batchSize <= 0) {
      throw new IllegalArgumentException(
        "Recovery batch size must be positive"
      );
    }

    this.batchSize = batchSize;
  }

  public synchronized void recoverDueEmails() {
    try {
      recoverBatch();
    } catch (DataAccessException | TransactionException exception) {
      log.warn(
        "Account email recovery failed: errorType={}",
        exception.getClass().getSimpleName()
      );
    }
  }

  private void recoverBatch() {
    var cutoff = cursor
      .map(RecoveryCursor::cutoff)
      .orElseGet(clock::instant);

    var emails = queue.findDueEmails(
      cutoff,
      cursor.map(RecoveryCursor::lastEmail),
      batchSize
    );

    for (var email : emails) {
      listener.submit(email.id());
    }

    cursor = emails.size() == batchSize
      ? Optional.of(new RecoveryCursor(cutoff, emails.getLast()))
      : Optional.empty();
  }

  private record RecoveryCursor(
    Instant cutoff,
    ScheduledEmail lastEmail
  ) {}
}
