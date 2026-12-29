package pl.lilimi.auth.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.ApplicationEventPublisher;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueuedAccountEmailDispatcherTest {

  private static final UUID EMAIL_ID = UUID.randomUUID();

  @Mock
  private AccountEmailRequestService requests;

  @Mock
  private ApplicationEventPublisher eventPublisher;

  @Mock
  private UserAccount account;

  private QueuedAccountEmailDispatcher dispatcher;

  @BeforeEach
  void setUp() {
    dispatcher = new QueuedAccountEmailDispatcher(
      requests,
      eventPublisher
    );
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldPublishEventForAcceptedRequest(
    AccountEmailType type
  ) {
    when(requests.create(account, type, "pl"))
      .thenReturn(Optional.of(EMAIL_ID));

    dispatcher.dispatch(account, type, "pl");

    verify(eventPublisher)
      .publishEvent(new AccountEmailRequested(EMAIL_ID));

    verifyNoMoreInteractions(eventPublisher);
  }

  @ParameterizedTest
  @EnumSource(AccountEmailType.class)
  void shouldNotPublishEventForRateLimitedRequest(
    AccountEmailType type
  ) {
    when(requests.create(account, type, "en"))
      .thenReturn(Optional.empty());

    dispatcher.dispatch(account, type, "en");

    verify(requests).create(account, type, "en");
    verifyNoInteractions(eventPublisher);
  }
}
