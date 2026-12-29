package pl.lilimi.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import pl.lilimi.CustomerMessagesTestSupport;
import pl.lilimi.auth.application.AccountMailSenderUnavailableException;
import pl.lilimi.auth.application.AccountMailService;
import pl.lilimi.shared.mail.MailSenderProperties;
import pl.lilimi.shop.PublicSiteProperties;
import pl.lilimi.shop.ShopProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountMailServiceTest {

  private static final String EMAIL = "customer@example.com";
  private static final String TOKEN = "a".repeat(43);

  @Mock
  private ObjectProvider<JavaMailSender> provider;

  @Mock
  private JavaMailSender sender;

  private AccountMailService service;

  @BeforeEach
  void setUp() {
    service = new AccountMailService(
      provider,
      new MailSenderProperties("sender@example.com"),
      new PublicSiteProperties("https://store.example.com/"),
      new ShopProperties("Test Shop", "support@example.com", true),
      CustomerMessagesTestSupport.createMessages()
    );
  }

  @ParameterizedTest
  @CsvSource({
    "pl, ustaw nowe hasło, Czas ważności linku: 30 min",
    "en, reset your password, valid for 30 min"
  })
  void shouldSendPasswordReset(String language, String subject, String expiry) {
    when(provider.getIfAvailable()).thenReturn(sender);

    service.sendPasswordReset(EMAIL, TOKEN, language);

    assertMessage(language, "reset-password", subject, expiry);
  }

  @ParameterizedTest
  @CsvSource({
    "pl, potwierdź adres e-mail, Czas ważności linku: 24 godz.",
    "en, verify your email address, valid for 24 h"
  })
  void shouldSendEmailVerification(String language, String subject, String expiry) {
    when(provider.getIfAvailable()).thenReturn(sender);

    service.sendEmailVerification(EMAIL, TOKEN, language);

    assertMessage(language, "verify-email", subject, expiry);
  }

  @Test
  void shouldUseEnglishForBothLinkAndMessageWhenLanguageIsUnsupported() {
    when(provider.getIfAvailable()).thenReturn(sender);

    service.sendEmailVerification(EMAIL, TOKEN, "de");

    assertMessage("en", "verify-email", "verify your email address", "valid for 24 h");
  }

  @Test
  void shouldReportUnavailableMailSender() {
    assertThatThrownBy(() ->
      service.sendPasswordReset(EMAIL, TOKEN, "pl")
    ).isInstanceOf(AccountMailSenderUnavailableException.class);
  }

  @Test
  void shouldPropagateMailDeliveryFailure() {
    when(provider.getIfAvailable()).thenReturn(sender);

    var failure = new MailSendException("SMTP unavailable");

    doThrow(failure)
      .when(sender).send(any(SimpleMailMessage.class));

    assertThatThrownBy(() ->
      service.sendEmailVerification(EMAIL, TOKEN, "en")
    ).isSameAs(failure);
  }

  @Test
  void shouldPropagateMailAuthenticationFailure() {
    when(provider.getIfAvailable()).thenReturn(sender);

    var failure = new MailAuthenticationException(
      "SMTP authentication failed"
    );

    doThrow(failure)
      .when(sender).send(any(SimpleMailMessage.class));

    assertThatThrownBy(() ->
      service.sendPasswordReset(EMAIL, TOKEN, "pl")
    ).isSameAs(failure);
  }

  private void assertMessage(String language, String action, String subject, String expiry) {
    var captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(sender).send(captor.capture());
    var message = captor.getValue();

    assertThat(message.getFrom()).isEqualTo("sender@example.com");
    assertThat(message.getTo()).containsExactly(EMAIL);
    assertThat(message.getSubject()).isEqualTo("Test Shop — " + subject);
    assertThat(message.getText())
      .contains("Test Shop", expiry)
      .containsOnlyOnce("https://store.example.com/" + language + "/account/" + action
        + "#token=" + TOKEN)
      .doesNotContain("Lilimi Studio", "{0}", "{1}", "{2}");
  }
}
