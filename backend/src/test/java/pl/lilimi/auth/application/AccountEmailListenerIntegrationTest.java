package pl.lilimi.auth.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockReset;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = {
  "lilimi.mail.account.enabled=true",
  "lilimi.mail.account.recovery-interval-seconds=30",
  "lilimi.mail.account.recovery-batch-size=25"
})
@Import(PostgresTestConfiguration.class)
class AccountEmailListenerIntegrationTest {

  @Autowired
  private ApplicationEventPublisher eventPublisher;

  @Autowired
  private TransactionTemplate transactions;

  @Autowired
  private AccountEmailRepository queue;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private Clock clock;

  @MockitoBean
  private AccountEmailProcessor processor;

  @MockitoBean(
    name = "accountEmailExecutor",
    enforceOverride = true
  )
  private ThreadPoolTaskExecutor executor;

  @MockitoBean(
    name = "accountEmailScheduler",
    enforceOverride = true,
    reset = MockReset.NONE
  )
  private ThreadPoolTaskScheduler scheduler;

  private UUID accountId;

  @AfterEach
  void removeTestAccount() {
    if (accountId != null) {
      jdbc.update(
        "DELETE FROM user_accounts WHERE id = ?",
        accountId
      );
    }
  }

  @Test
  void shouldScheduleEmailOnlyAfterCommit() {
    var emailId = UUID.randomUUID();

    transactions.executeWithoutResult(_ -> {
      eventPublisher.publishEvent(
        new AccountEmailRequested(emailId)
      );

      verify(executor, never()).execute(any(Runnable.class));
      verifyNoInteractions(processor);
    });

    var task = ArgumentCaptor.forClass(Runnable.class);

    verify(executor).execute(task.capture());
    verifyNoInteractions(processor);

    task.getValue().run();

    verify(processor).process(emailId);
  }

  @Test
  void shouldNotScheduleEmailAfterRollback() {
    transactions.executeWithoutResult(status -> {
      eventPublisher.publishEvent(
        new AccountEmailRequested(UUID.randomUUID())
      );

      status.setRollbackOnly();
    });

    verify(executor, never()).execute(any(Runnable.class));
    verifyNoInteractions(processor);
  }

  @Test
  void shouldIgnoreEventPublishedOutsideTransaction() {
    eventPublisher.publishEvent(
      new AccountEmailRequested(UUID.randomUUID())
    );

    verify(executor, never()).execute(any(Runnable.class));
    verifyNoInteractions(processor);
  }

  @Test
  void shouldRegisterRecoveryScheduleOnApplicationStartup() {
    verify(scheduler).scheduleWithFixedDelay(
      any(Runnable.class),
      any(Instant.class),
      eq(Duration.ofSeconds(30))
    );
  }

  @Test
  void shouldRecoverPendingEmailWithoutApplicationEvent() {
    var emailId = enqueueEmailWithoutEvent();

    verify(executor, never()).execute(any(Runnable.class));

    var recoveryTask = ArgumentCaptor.forClass(Runnable.class);

    verify(scheduler).scheduleWithFixedDelay(
      recoveryTask.capture(),
      any(Instant.class),
      eq(Duration.ofSeconds(30))
    );

    recoveryTask.getValue().run();

    var deliveryTask = ArgumentCaptor.forClass(Runnable.class);

    verify(executor).execute(deliveryTask.capture());

    deliveryTask.getValue().run();

    verify(processor).process(emailId);
  }

  private UUID enqueueEmailWithoutEvent() {
    return transactions.execute(_ -> {
      var account = new UserAccount(
        "listener-" + UUID.randomUUID() + "@example.com",
        "test-password-hash",
        UserRole.CUSTOMER
      );

      accounts.saveAndFlush(account);
      accountId = account.getId();

      var now = clock.instant();

      return queue.enqueue(
        account,
        AccountEmailType.PASSWORD_RESET,
        "pl",
        now,
        now.plusSeconds(1800)
      );
    });
  }
}
