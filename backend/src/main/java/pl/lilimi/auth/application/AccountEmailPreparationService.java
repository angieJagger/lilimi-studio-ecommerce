package pl.lilimi.auth.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.persistence.AccountEmailRepository;
import pl.lilimi.auth.persistence.AccountEmailRepository.Claim;
import pl.lilimi.auth.persistence.UserAccountRepository;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class AccountEmailPreparationService {

  private final AccountEmailRepository queue;
  private final UserAccountRepository accounts;
  private final PasswordResetService passwordResetService;
  private final EmailVerificationService verificationService;
  private final Clock clock;

  public AccountEmailPreparationService(
    AccountEmailRepository queue,
    UserAccountRepository accounts,
    PasswordResetService passwordResetService,
    EmailVerificationService verificationService,
    Clock clock
  ) {
    this.queue = queue;
    this.accounts = accounts;
    this.passwordResetService = passwordResetService;
    this.verificationService = verificationService;
    this.clock = clock;
  }

  @Transactional
  public Optional<PreparedEmail> prepare(UUID id) {
    Objects.requireNonNull(id, "Email ID is required");

    return queue.claim(id, clock.instant())
      .flatMap(this::prepareClaimedEmail);
  }

  private Optional<PreparedEmail> prepareClaimedEmail(Claim claim) {
    try {
      return prepareForAccount(claim);
    } catch (RuntimeException exception) {
      throw new AccountEmailPreparationException(claim, exception);
    }
  }

  private Optional<PreparedEmail> prepareForAccount(Claim claim) {
    var account = accounts.findByIdForUpdate(claim.accountId())
      .orElse(null);

    if (account == null || !isRequestCurrent(account, claim)) {
      queue.cancelObsolete(claim);
      return Optional.empty();
    }

    var rawToken = switch (claim.type()) {
      case PASSWORD_RESET ->
        passwordResetService.issueToken(account.getId());
      case EMAIL_VERIFICATION ->
        verificationService.issueToken(account.getId());
    };

    accounts.flush();

    return Optional.of(new PreparedEmail(
      claim,
      account.getEmail(),
      rawToken
    ));
  }

  private boolean isRequestCurrent(UserAccount account, Claim claim) {
    if (
      !clock.instant().isBefore(claim.expiresAt()) ||
        account.getCredentialsVersion() != claim.credentialsVersion()
    ) {
      return false;
    }

    return switch (claim.type()) {
      case PASSWORD_RESET -> account.canResetPassword();
      case EMAIL_VERIFICATION -> account.canReceiveEmailVerification();
    };
  }

  public record PreparedEmail(
    Claim claim,
    String email,
    String rawToken
  ) {
    void sendVia(AccountMailService mailService) {
      switch (claim.type()) {
        case PASSWORD_RESET -> mailService.sendPasswordReset(
          email, rawToken, claim.language()
        );
        case EMAIL_VERIFICATION -> mailService.sendEmailVerification(
          email, rawToken, claim.language()
        );
      }
    }

    @Override
    public String toString() {
      return "PreparedEmail[type=" + claim.type() + ", redacted]";
    }
  }
}
