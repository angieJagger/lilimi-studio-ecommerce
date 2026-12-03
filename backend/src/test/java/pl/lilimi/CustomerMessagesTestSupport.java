package pl.lilimi;

import org.springframework.context.support.ResourceBundleMessageSource;
import pl.lilimi.shared.i18n.CustomerMessages;

public final class CustomerMessagesTestSupport {

  private CustomerMessagesTestSupport() {
  }

  public static CustomerMessages createMessages() {
    var source = new ResourceBundleMessageSource();
    source.setBasename("i18n/customer-messages");
    source.setDefaultEncoding("UTF-8");
    source.setFallbackToSystemLocale(false);

    return new CustomerMessages(source);
  }
}
