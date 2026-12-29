package pl.lilimi.auth.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.core.task.TaskExecutor;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;

public class AccountEmailListener {

  private static final Logger log =
    LoggerFactory.getLogger(AccountEmailListener.class);

  private final AccountEmailProcessor processor;
  private final TaskExecutor executor;

  private final Set<UUID> scheduled =
    ConcurrentHashMap.newKeySet();

  public AccountEmailListener(
    AccountEmailProcessor processor,
    TaskExecutor executor
  ) {
    this.processor = processor;
    this.executor = executor;
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onEmailRequested(AccountEmailRequested event) {
    submit(event.emailId());
  }

  boolean submit(UUID emailId) {
    Objects.requireNonNull(emailId, "Email ID is required");

    if (!scheduled.add(emailId)) {
      return false;
    }

    try {
      executor.execute(() -> execute(emailId));
      return true;
    } catch (RejectedExecutionException exception) {
      scheduled.remove(emailId);

      log.warn(
        "Account email execution rejected: emailId={}, errorType={}",
        emailId,
        exception.getClass().getSimpleName()
      );

      return false;
    }
  }

  private void execute(UUID emailId) {
    try {
      processor.process(emailId);
    } catch (RuntimeException exception) {
      log.error(
        "Account email processing interrupted: emailId={}, errorType={}",
        emailId,
        exception.getClass().getSimpleName()
      );
    } finally {
      scheduled.remove(emailId);
    }
  }
}
