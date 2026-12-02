package pl.lilimi.payment.stripe;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
  prefix = "lilimi.payments.stripe",
  name = "enabled",
  havingValue = "true"
)
public class PaymentMethodLookupSchedulingConfiguration {

  @Bean(name = "paymentMethodScheduler")
  public ThreadPoolTaskScheduler paymentMethodScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("payment-method-");
    scheduler.setRemoveOnCancelPolicy(true);
    scheduler.setWaitForTasksToCompleteOnShutdown(false);
    return scheduler;
  }
}
