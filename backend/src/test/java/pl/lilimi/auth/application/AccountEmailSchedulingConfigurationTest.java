package pl.lilimi.auth.application;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.shared.mail.AccountEmailProperties;
import pl.lilimi.shared.mail.MailSenderConfiguration;

import java.time.Clock;
import java.util.concurrent.ThreadPoolExecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AccountEmailSchedulingConfigurationTest {

  private final ApplicationContextRunner contextRunner =
    new ApplicationContextRunner()
      .withInitializer(context -> {
        var sources = context.getEnvironment().getPropertySources();

        sources.remove(
          StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME
        );
        sources.remove(
          StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME
        );
      })
      .withUserConfiguration(
        TestConfiguration.class,
        MailSenderConfiguration.class,
        AccountEmailSchedulingConfiguration.class
      )
      .withBean(
        AccountEmailProcessor.class,
        () -> mock(AccountEmailProcessor.class)
      )
      .withBean(
        AccountEmailRepository.class,
        () -> mock(AccountEmailRepository.class)
      )
      .withBean(Clock.class, Clock::systemUTC);

  @Configuration(proxyBeanMethods = false)
  @PropertySource(value = "classpath:application.properties", encoding = "UTF-8")
  static class TestConfiguration {
  }

  @Test
  void shouldLoadDefaultAccountEmailProperties() {
    contextRunner.run(context -> {
      assertThat(context).hasNotFailed();

      var properties = context.getBean(AccountEmailProperties.class);

      assertThat(properties.enabled()).isFalse();
      assertThat(properties.concurrency()).isEqualTo(2);
      assertThat(properties.queueCapacity()).isEqualTo(50);
      assertThat(properties.recoveryIntervalSeconds()).isEqualTo(30);
      assertThat(properties.recoveryBatchSize()).isEqualTo(25);
    });
  }

  @Test
  void shouldNotCreateExecutorOrListenerWhenDisabled() {
    contextRunner
      .withPropertyValues("lilimi.mail.account.enabled=false")
      .run(context -> {
        assertThat(context).hasNotFailed();
        assertThat(context).doesNotHaveBean("accountEmailExecutor");
        assertThat(context).doesNotHaveBean(AccountEmailListener.class);
        assertThat(context).doesNotHaveBean("accountEmailScheduler");
        assertThat(context).doesNotHaveBean(AccountEmailRecovery.class);
        assertThat(context).doesNotHaveBean("accountEmailRecoveryStarter");
      });
  }

  @Test
  void shouldCreateExecutorAndListenerWhenEnabled() {
    contextRunner
      .withPropertyValues("lilimi.mail.account.enabled=true")
      .run(context -> {
        assertThat(context).hasNotFailed();
        assertThat(context).hasBean("accountEmailExecutor");
        assertThat(context).hasSingleBean(AccountEmailListener.class);

        var executor = context.getBean(
          "accountEmailExecutor",
          ThreadPoolTaskExecutor.class
        );

        assertThat(executor.getCorePoolSize()).isEqualTo(2);
        assertThat(executor.getMaxPoolSize()).isEqualTo(2);
        assertThat(executor.getQueueCapacity()).isEqualTo(50);
        assertThat(executor.getThreadNamePrefix())
          .isEqualTo("account-email-");

        assertThat(
          executor.getThreadPoolExecutor().getRejectedExecutionHandler()
        ).isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
      });
  }

  @Test
  void shouldConfigureDedicatedRecoveryScheduler() {
    contextRunner
      .withPropertyValues("lilimi.mail.account.enabled=true")
      .run(context -> {
        assertThat(context).hasNotFailed();

        assertThat(context).hasSingleBean(AccountEmailRecovery.class);
        assertThat(context).hasBean("accountEmailRecoveryStarter");

        var scheduler = context.getBean(
          "accountEmailScheduler",
          ThreadPoolTaskScheduler.class
        );

        assertThat(scheduler.getThreadNamePrefix())
          .isEqualTo("account-email-recovery-");

        assertThat(
          scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()
        ).isEqualTo(1);

        assertThat(
          scheduler.getScheduledThreadPoolExecutor()
            .getRemoveOnCancelPolicy()
        ).isTrue();
      });
  }

  @Test
  void shouldApplyCustomAccountEmailProperties() {
    contextRunner
      .withPropertyValues(
        "lilimi.mail.account.enabled=true",
        "lilimi.mail.account.concurrency=4",
        "lilimi.mail.account.queue-capacity=100",
        "lilimi.mail.account.recovery-interval-seconds=60",
        "lilimi.mail.account.recovery-batch-size=40"
      )
      .run(context -> {
        assertThat(context).hasNotFailed();

        var properties = context.getBean(AccountEmailProperties.class);

        var executor = context.getBean(
          "accountEmailExecutor",
          ThreadPoolTaskExecutor.class
        );

        assertThat(properties.enabled()).isTrue();
        assertThat(properties.recoveryIntervalSeconds()).isEqualTo(60);
        assertThat(properties.recoveryBatchSize()).isEqualTo(40);

        assertThat(executor.getCorePoolSize()).isEqualTo(4);
        assertThat(executor.getMaxPoolSize()).isEqualTo(4);
        assertThat(executor.getQueueCapacity()).isEqualTo(100);
      });
  }

  @ParameterizedTest
  @CsvSource({
    "concurrency, 0",
    "concurrency, 11",
    "queue-capacity, 0",
    "queue-capacity, 1001",
    "recovery-interval-seconds, 4",
    "recovery-interval-seconds, 3601",
    "recovery-batch-size, 0",
    "recovery-batch-size, 501"
  })
  void shouldRejectInvalidAccountEmailProperties(
    String property,
    int value
  ) {
    contextRunner
      .withPropertyValues(
        "lilimi.mail.account.enabled=true",
        "lilimi.mail.account." + property + "=" + value
      )
      .run(context -> {
        assertThat(context).hasFailed();

        assertThat(context.getStartupFailure())
          .hasRootCauseInstanceOf(BindValidationException.class);
      });
  }
}
