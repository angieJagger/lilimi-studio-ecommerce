package pl.lilimi.auth.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;

@Service
@ConditionalOnProperty(
  prefix = "lilimi.mail.account",
  name = "enabled",
  havingValue = "true"
)
public class QueuedAccountEmailDispatcher
  implements AccountEmailDispatcher {

  private final AccountEmailRequestService requests;
  private final ApplicationEventPublisher eventPublisher;

  public QueuedAccountEmailDispatcher(
    AccountEmailRequestService requests,
    ApplicationEventPublisher eventPublisher
  ) {
    this.requests = requests;
    this.eventPublisher = eventPublisher;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void dispatch(
    UserAccount account,
    AccountEmailType type,
    String language
  ) {
    requests.create(account, type, language)
      .map(AccountEmailRequested::new)
      .ifPresent(eventPublisher::publishEvent);
  }
}
