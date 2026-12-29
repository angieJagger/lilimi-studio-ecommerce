package pl.lilimi.inquiry.application;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.TaskScheduler;

import java.time.Clock;
import java.time.Duration;

import pl.lilimi.inquiry.persistence.InquiryConfirmationEmailRepository;
import pl.lilimi.shared.mail.InquiryConfirmationProperties;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
  prefix = "lilimi.mail.inquiry-confirmation",
  name = "enabled",
  havingValue = "true"
)
public class InquiryConfirmationSchedulingConfiguration {

  @Bean(name = "inquiryConfirmationScheduler", defaultCandidate = false)
  public ThreadPoolTaskScheduler inquiryConfirmationScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("inquiry-confirmation-");
    scheduler.setRemoveOnCancelPolicy(true);
    scheduler.setWaitForTasksToCompleteOnShutdown(false);
    return scheduler;
  }

  @Bean
  public InquiryConfirmationListener inquiryConfirmationListener(
    InquiryConfirmationEmailProcessor processor,
    InquiryConfirmationEmailRepository queue,
    @Qualifier("inquiryConfirmationScheduler") TaskScheduler scheduler,
    Clock clock,
    InquiryConfirmationProperties properties
  ) {
    return new InquiryConfirmationListener(
      processor,
      queue,
      scheduler,
      clock,
      properties.recoveryBatchSize()
    );
  }

  @Bean
  public ApplicationListener<ApplicationReadyEvent> inquiryConfirmationRecovery(
    InquiryConfirmationListener listener,
    InquiryConfirmationProperties properties,
    @Qualifier("inquiryConfirmationScheduler") TaskScheduler scheduler,
    Clock clock
  ) {
    var interval = Duration.ofMinutes(properties.recoveryIntervalMinutes());

    return _ -> scheduler.scheduleWithFixedDelay(
      listener::recoverDueConfirmations,
      clock.instant().plus(interval),
      interval
    );
  }
}
