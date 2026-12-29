package pl.lilimi.auth.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.util.Locale;

@Service
public class ResendEmailVerificationService {

  private final UserAccountRepository accounts;
  private final AccountEmailDispatcher emailDispatcher;

  public ResendEmailVerificationService(
    UserAccountRepository accounts,
    AccountEmailDispatcher emailDispatcher
  ) {
    this.accounts = accounts;
    this.emailDispatcher = emailDispatcher;
  }

  @Transactional
  public void resend(String email, String language) {
    String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

    accounts.findByEmailForUpdate(normalizedEmail)
      .filter(UserAccount::canReceiveEmailVerification)
      .ifPresent(account -> emailDispatcher.dispatch(
        account,
        AccountEmailType.EMAIL_VERIFICATION,
        language
      ));
  }
}
