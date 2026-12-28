package pl.lilimi.auth.application;

import pl.lilimi.auth.domain.AccountEmailType;
import pl.lilimi.auth.domain.UserAccount;

public interface AccountEmailDispatcher {

  void dispatch(
    UserAccount account,
    AccountEmailType type,
    String language
  );
}
