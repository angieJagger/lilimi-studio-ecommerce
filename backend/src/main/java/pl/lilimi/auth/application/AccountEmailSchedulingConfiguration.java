package pl.lilimi.auth.application;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.shared.mail.AccountEmailProperties;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
  prefix = "lilimi.mail.account",
  name = "enabled",
  havingValue = "true"
)
public class AccountEmailSchedulingConfiguration {

  @Bean(name = "accountEmailExecutor", defaultCandidate = false)
  public ThreadPoolTaskExecutor accountEmailExecutor(
    AccountEmailProperties properties
  ) {
    var executor = new ThreadPoolTaskExecutor();

    executor.setCorePoolSize(properties.concurrency());
    executor.setMaxPoolSize(properties.concurrency());
    executor.setQueueCapacity(properties.queueCapacity());
    executor.setThreadNamePrefix("account-email-");
    executor.setRejectedExecutionHandler(
      new ThreadPoolExecutor.AbortPolicy()
    );
    executor.setWaitForTasksToCompleteOnShutdown(false);
    executor.setAwaitTerminationSeconds(30);

    return executor;
  }

  @Bean(name = "accountEmailScheduler", defaultCandidate = false)
  public ThreadPoolTaskScheduler accountEmailScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();

    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("account-email-recovery-");
    scheduler.setRemoveOnCancelPolicy(true);
    scheduler.setWaitForTasksToCompleteOnShutdown(false);

    return scheduler;
  }

  @Bean
  public AccountEmailListener accountEmailListener(
    AccountEmailProcessor processor,
    @Qualifier("accountEmailExecutor") TaskExecutor executor
  ) {
    return new AccountEmailListener(processor, executor);
  }

  @Bean
  public AccountEmailRecovery accountEmailRecovery(
    AccountEmailRepository queue,
    AccountEmailListener listener,
    Clock clock,
    AccountEmailProperties properties
  ) {
    return new AccountEmailRecovery(
      queue,
      listener,
      clock,
      properties.recoveryBatchSize()
    );
  }

  @Bean
  public ApplicationListener<ApplicationReadyEvent> accountEmailRecoveryStarter(
    AccountEmailRecovery recovery,
    AccountEmailProperties properties,
    @Qualifier("accountEmailScheduler") TaskScheduler scheduler,
    Clock clock
  ) {
    var interval = Duration.ofSeconds(
      properties.recoveryIntervalSeconds()
    );

    var started = new AtomicBoolean();

    return _ -> {
      if (started.compareAndSet(false, true)) {
        scheduler.scheduleWithFixedDelay(
          recovery::recoverDueEmails,
          clock.instant(),
          interval
        );
      }
    };
  }
}
