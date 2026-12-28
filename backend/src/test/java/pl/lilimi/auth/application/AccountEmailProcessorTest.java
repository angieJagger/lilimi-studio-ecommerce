package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.NoSuchMessageException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;

import pl.lilimi.auth.application.AccountEmailPreparationService.PreparedEmail;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountEmailProcessorTest {

  private static final UUID EMAIL_ID = UUID.randomUUID();
  private static final UUID ACCOUNT_ID = UUID.randomUUID();

  private static final String EMAIL = "customer@example.com";
  private static final String RAW_TOKEN = "a".repeat(43);

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  @Mock
  private AccountEmailPreparationService preparationService;

  @Mock
  private AccountEmailRepository queue;

  @Mock
  private AccountMailService mailService;

  @Mock
  private Clock clock;

  private AccountEmailProcessor processor;

  @BeforeEach
  void setUp() {
    processor = new AccountEmailProcessor(
      preparationService,
      queue,
      mailService,
      clock
    );
  }

  @Test
  void shouldSendAndCompletePasswordResetEmail() {
    var prepared = givenPreparedEmail(
      AccountEmailType.PASSWORD_RESET
    );

    when(queue.complete(prepared.claim(), NOW)).thenReturn(true);

    processor.process(EMAIL_ID);

    var order = inOrder(preparationService, mailService, queue);

    order.verify(preparationService).prepare(EMAIL_ID);
    order.verify(mailService).sendPasswordReset(
      EMAIL, RAW_TOKEN, "pl"
    );
    order.verify(queue).complete(prepared.claim(), NOW);

    verifyNoMoreInteractions(mailService, queue);
  }

  @Test
  void shouldSendAndCompleteVerificationEmail() {
    var prepared = givenPreparedEmail(
      AccountEmailType.EMAIL_VERIFICATION
    );

    when(queue.complete(prepared.claim(), NOW)).thenReturn(true);

    processor.process(EMAIL_ID);

    var order = inOrder(preparationService, mailService, queue);

    order.verify(preparationService).prepare(EMAIL_ID);
    order.verify(mailService).sendEmailVerification(
      EMAIL, RAW_TOKEN, "pl"
    );
    order.verify(queue).complete(prepared.claim(), NOW);

    verifyNoMoreInteractions(mailService, queue);
  }

  @Test
  void shouldSkipUnavailableOrObsoleteEmail() {
    when(preparationService.prepare(EMAIL_ID))
      .thenReturn(Optional.empty());

    processor.process(EMAIL_ID);

    verifyNoInteractions(mailService, queue);
  }

  @ParameterizedTest
  @MethodSource("deliveryFailures")
  void shouldClassifyAndRecordDeliveryFailure(
    RuntimeException exception,
    String expectedCode
  ) {
    var prepared = givenPreparedEmail(
      AccountEmailType.PASSWORD_RESET
    );

    doThrow(exception)
      .when(mailService)
      .sendPasswordReset(EMAIL, RAW_TOKEN, "pl");

    when(queue.recordFailure(prepared.claim(), NOW, expectedCode))
      .thenReturn(true);

    processor.process(EMAIL_ID);

    verify(queue).recordFailure(
      prepared.claim(), NOW, expectedCode
    );

    verify(queue, never()).complete(any(), any());
    verifyNoMoreInteractions(queue);
  }

  @Test
  void shouldNotRetryWhenCompletionIsRejected() {
    var prepared = givenPreparedEmail(
      AccountEmailType.PASSWORD_RESET
    );

    when(queue.complete(prepared.claim(), NOW)).thenReturn(false);

    processor.process(EMAIL_ID);

    verify(mailService).sendPasswordReset(EMAIL, RAW_TOKEN, "pl");
    verify(queue).complete(prepared.claim(), NOW);

    verifyNoMoreInteractions(mailService, queue);
  }

  @Test
  void shouldNotRetryWhenFailureRecordingIsRejected() {
    var prepared = givenPreparedEmail(
      AccountEmailType.EMAIL_VERIFICATION
    );

    doThrow(new MailSendException("SMTP unavailable"))
      .when(mailService)
      .sendEmailVerification(EMAIL, RAW_TOKEN, "pl");

    when(queue.recordFailure(
      prepared.claim(), NOW, "MAIL_SEND_FAILED"
    )).thenReturn(false);

    processor.process(EMAIL_ID);

    verify(mailService).sendEmailVerification(
      EMAIL, RAW_TOKEN, "pl"
    );

    verify(queue).recordFailure(
      prepared.claim(), NOW, "MAIL_SEND_FAILED"
    );

    verifyNoMoreInteractions(mailService, queue);
  }

  @Test
  void shouldNotTreatCompletionDatabaseFailureAsDeliveryFailure() {
    var prepared = givenPreparedEmail(
      AccountEmailType.PASSWORD_RESET
    );

    var failure = new DataAccessResourceFailureException(
      "Database unavailable"
    );

    when(queue.complete(prepared.claim(), NOW))
      .thenThrow(failure);

    assertThatThrownBy(() -> processor.process(EMAIL_ID))
      .isSameAs(failure);

    verify(mailService).sendPasswordReset(EMAIL, RAW_TOKEN, "pl");
    verify(queue).complete(prepared.claim(), NOW);

    verify(queue, never()).recordFailure(
      any(), any(), anyString()
    );

    verifyNoMoreInteractions(mailService, queue);
  }

  @Test
  void shouldRejectMissingEmailId() {
    assertThatThrownBy(() -> processor.process(null))
      .isInstanceOf(NullPointerException.class);

    verifyNoInteractions(preparationService, mailService, queue);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void shouldHandlePreparationFailureWithoutSendingEmail(
    boolean recorded
  ) {
    var claim = new Claim(
      EMAIL_ID,
      ACCOUNT_ID,
      AccountEmailType.PASSWORD_RESET,
      "pl",
      0L,
      UUID.randomUUID(),
      1,
      NOW.plusSeconds(1800)
    );

    var failure = new AccountEmailPreparationException(
      claim,
      new IllegalStateException("Token preparation failed")
    );

    when(preparationService.prepare(EMAIL_ID))
      .thenThrow(failure);

    when(clock.instant()).thenReturn(NOW);

    when(queue.recordPreparationFailure(claim, NOW))
      .thenReturn(recorded);

    processor.process(EMAIL_ID);

    verify(queue).recordPreparationFailure(claim, NOW);
    verifyNoInteractions(mailService);
    verifyNoMoreInteractions(queue);
  }

  private static Stream<Arguments> deliveryFailures() {
    return Stream.of(
      Arguments.of(
        new AccountMailSenderUnavailableException(),
        "SMTP_UNAVAILABLE"
      ),
      Arguments.of(
        new MailAuthenticationException("Authentication failed"),
        "SMTP_AUTHENTICATION_FAILED"
      ),
      Arguments.of(
        new MailPreparationException("Preparation failed"),
        "MESSAGE_PREPARATION_FAILED"
      ),
      Arguments.of(
        new NoSuchMessageException("mail.subject"),
        "MESSAGE_TRANSLATION_MISSING"
      ),
      Arguments.of(
        new IllegalArgumentException("Invalid message"),
        "MESSAGE_PREPARATION_FAILED"
      ),
      Arguments.of(
        new MailSendException("Delivery failed"),
        "MAIL_SEND_FAILED"
      )
    );
  }

  private PreparedEmail givenPreparedEmail(AccountEmailType type) {
    var claim = new Claim(
      EMAIL_ID,
      ACCOUNT_ID,
      type,
      "pl",
      0L,
      UUID.randomUUID(),
      1,
      NOW.plusSeconds(1800)
    );

    var prepared = new PreparedEmail(claim, EMAIL, RAW_TOKEN);

    when(preparationService.prepare(EMAIL_ID))
      .thenReturn(Optional.of(prepared));

    when(clock.instant()).thenReturn(NOW);

    return prepared;
  }
}
