package pl.lilimi.shared.i18n;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class CustomerMessages {

  private final MessageSource messageSource;

  public CustomerMessages(MessageSource messageSource) {
    this.messageSource = messageSource;
  }

  public static String languageCode(String language) {
    return "pl".equals(language) ? "pl" : "en";
  }

  public String text(
    String language,
    String key,
    Object... arguments
  ) {
    Locale locale = Locale.forLanguageTag(languageCode(language));

    return messageSource.getMessage(
      key,
      arguments,
      locale
    );
  }
}
