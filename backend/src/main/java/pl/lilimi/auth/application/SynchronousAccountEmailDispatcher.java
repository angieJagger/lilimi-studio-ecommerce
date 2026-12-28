package pl.lilimi.auth.application;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.persistence.AccountEmailRepository;

import java.time.Clock;
import java.util.UUID;

@Service
@ConditionalOnProperty(
  prefix = "lilimi.mail.account",
  name = "enabled",
  havingValue = "false",
  matchIfMissing = true
)
public class SynchronousAccountEmailDispatcher
  implements AccountEmailDispatcher {

  private final AccountEmailRequestService requests;
  private final AccountEmailPreparationService preparationService;
  private final AccountEmailRepository queue;
  private final AccountMailService mailService;
  private final Clock clock;

  public SynchronousAccountEmailDispatcher(
    AccountEmailRequestService requests,
    AccountEmailPreparationService preparationService,
    AccountEmailRepository queue,
    AccountMailService mailService,
    Clock clock
  ) {
    this.requests = requests;
    this.preparationService = preparationService;
    this.queue = queue;
    this.mailService = mailService;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void dispatch(
    UserAccount account,
    AccountEmailType type,
    String language
  ) {
    requests.create(account, type, language)
      .ifPresent(this::deliver);
  }

  private void deliver(UUID emailId) {
    var prepared = preparationService.prepare(emailId)
      .orElseThrow(() -> new IllegalStateException(
        "New account email could not be prepared"
      ));

    var claim = prepared.claim();

    switch (claim.type()) {
      case PASSWORD_RESET -> mailService.sendPasswordReset(
        prepared.email(),
        prepared.rawToken(),
        claim.language()
      );
      case EMAIL_VERIFICATION -> mailService.sendEmailVerification(
        prepared.email(),
        prepared.rawToken(),
        claim.language()
      );
    }

    if (!queue.complete(claim, clock.instant())) {
      throw new IllegalStateException(
        "Account email completion failed"
      );
    }
  }
}
