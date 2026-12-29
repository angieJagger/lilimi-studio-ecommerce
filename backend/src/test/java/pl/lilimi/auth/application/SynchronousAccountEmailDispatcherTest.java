package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.mail.MailSendException;

import pl.lilimi.auth.application.AccountEmailPreparationService.PreparedEmail;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SynchronousAccountEmailDispatcherTest {

  private static final UUID EMAIL_ID = UUID.randomUUID();
  private static final UUID ACCOUNT_ID = UUID.randomUUID();

  private static final String EMAIL = "customer@example.com";
  private static final String RAW_TOKEN = "a".repeat(43);

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  private static final Clock CLOCK =
    Clock.fixed(NOW, ZoneOffset.UTC);

  @Mock
  private AccountEmailRequestService requests;

  @Mock
  private AccountEmailPreparationService preparationService;

  @Mock
  private AccountEmailRepository queue;

  @Mock
  private AccountMailService mailService;

  @Mock
  private UserAccount account;

  private SynchronousAccountEmailDispatcher dispatcher;

  @BeforeEach
  void setUp() {
    dispatcher = new SynchronousAccountEmailDispatcher(
      requests,
      preparationService,
      queue,
      mailService,
      CLOCK
    );
  }

  @Test
  void shouldSendAndCompletePasswordResetEmail() {
    var type = AccountEmailType.PASSWORD_RESET;
    var prepared = givenPreparedEmail(type);

    when(queue.complete(prepared.claim(), NOW))
      .thenReturn(true);

    dispatcher.dispatch(account, type, "pl");

    var order = inOrder(
      requests, preparationService, mailService, queue
    );

    order.verify(requests).create(account, type, "pl");
    order.verify(preparationService).prepare(EMAIL_ID);
    order.verify(mailService).sendPasswordReset(
      EMAIL, RAW_TOKEN, "pl"
    );
    order.verify(queue).complete(prepared.claim(), NOW);

    verifyNoMoreInteractions(mailService, queue);
  }

  @Test
  void shouldSendAndCompleteVerificationEmail() {
    var type = AccountEmailType.EMAIL_VERIFICATION;
    var prepared = givenPreparedEmail(type);

    when(queue.complete(prepared.claim(), NOW))
      .thenReturn(true);

    dispatcher.dispatch(account, type, "pl");

    var order = inOrder(
      requests, preparationService, mailService, queue
    );

    order.verify(requests).create(account, type, "pl");
    order.verify(preparationService).prepare(EMAIL_ID);
    order.verify(mailService).sendEmailVerification(
      EMAIL, RAW_TOKEN, "pl"
    );
    order.verify(queue).complete(prepared.claim(), NOW);

    verifyNoMoreInteractions(mailService, queue);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldSkipDeliveryForRateLimitedRequest(
    AccountEmailType type
  ) {
    when(requests.create(account, type, "pl"))
      .thenReturn(Optional.empty());

    dispatcher.dispatch(account, type, "pl");

    verify(requests).create(account, type, "pl");

    verifyNoInteractions(
      preparationService, mailService, queue
    );
  }

  @Test
  void shouldRejectRequestThatCannotBePrepared() {
    var type = AccountEmailType.PASSWORD_RESET;

    when(requests.create(account, type, "pl"))
      .thenReturn(Optional.of(EMAIL_ID));

    when(preparationService.prepare(EMAIL_ID))
      .thenReturn(Optional.empty());

    assertThatThrownBy(
      () -> dispatcher.dispatch(account, type, "pl")
    )
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("New account email could not be prepared");

    verifyNoInteractions(mailService, queue);
  }

  @Test
  void shouldPropagateMailFailureWithoutCompletingEmail() {
    var type = AccountEmailType.PASSWORD_RESET;
    givenPreparedEmail(type);

    var failure = new MailSendException("Delivery failed");

    doThrow(failure)
      .when(mailService)
      .sendPasswordReset(EMAIL, RAW_TOKEN, "pl");

    assertThatThrownBy(
      () -> dispatcher.dispatch(account, type, "pl")
    ).isSameAs(failure);

    verifyNoInteractions(queue);
  }

  @Test
  void shouldFailWhenEmailCompletionIsRejected() {
    var type = AccountEmailType.EMAIL_VERIFICATION;
    var prepared = givenPreparedEmail(type);

    when(queue.complete(prepared.claim(), NOW))
      .thenReturn(false);

    assertThatThrownBy(
      () -> dispatcher.dispatch(account, type, "pl")
    )
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Account email completion failed");

    var order = inOrder(mailService, queue);

    order.verify(mailService).sendEmailVerification(
      EMAIL, RAW_TOKEN, "pl"
    );
    order.verify(queue).complete(prepared.claim(), NOW);

    verifyNoMoreInteractions(mailService, queue);
  }

  private PreparedEmail givenPreparedEmail(
    AccountEmailType type
  ) {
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

    var prepared = new PreparedEmail(
      claim, EMAIL, RAW_TOKEN
    );

    when(requests.create(account, type, "pl"))
      .thenReturn(Optional.of(EMAIL_ID));

    when(preparationService.prepare(EMAIL_ID))
      .thenReturn(Optional.of(prepared));

    return prepared;
  }
}
