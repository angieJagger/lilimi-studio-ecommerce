package pl.lilimi.order.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
  prefix = "lilimi.mail.purchase-document",
  name = "enabled",
  havingValue = "true",
  matchIfMissing = false
)
public class PurchaseDocumentSchedulingConfiguration {

  private static final Logger log = LoggerFactory.getLogger(
    PurchaseDocumentSchedulingConfiguration.class
  );

  private static final int BATCH_SIZE = 10;

  private final PurchaseDocumentProcessor processor;

  public PurchaseDocumentSchedulingConfiguration(
    PurchaseDocumentProcessor processor
  ) {
    this.processor = processor;
  }

  @Scheduled(
    initialDelayString =
      "${lilimi.mail.purchase-document.initial-delay-ms:10000}",
    fixedDelayString =
      "${lilimi.mail.purchase-document.poll-delay-ms:10000}"
  )
  public void processQueue() {
    try {
      for (int index = 0; index < BATCH_SIZE; index++) {
        if (!processor.processNext()) {
          return;
        }
      }
    } catch (RuntimeException exception) {
      log.error(
        "Purchase document queue processing failed. "
          + "Processing will be attempted again on the next scheduled run."
      );
    }
  }
}
