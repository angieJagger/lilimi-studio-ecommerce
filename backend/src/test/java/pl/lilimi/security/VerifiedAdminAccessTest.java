package pl.lilimi.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.test.util.ReflectionTestUtils;
import pl.lilimi.auth.application.AccountPrincipal;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.mfa.AdminMfaSession;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VerifiedAdminAccessTest {

  private final AuthorizationManager<RequestAuthorizationContext> access =
    SecurityConfig.verifiedAdminAccess();

  @Test
  void shouldAllowVerifiedAdministrator() {
    var admin = principal(UserRole.ADMIN);
    var session = new MockHttpSession();

    AdminMfaSession.markVerified(session, admin);

    assertThat(isGranted(authenticated(admin), session)).isTrue();
  }

  @Test
  void shouldRejectAdministratorWithoutMfa() {
    var admin = principal(UserRole.ADMIN);

    assertThat(isGranted(authenticated(admin), new MockHttpSession()))
      .isFalse();
  }

  @Test
  void shouldRejectAdministratorWithoutSession() {
    var admin = principal(UserRole.ADMIN);

    assertThat(isGranted(authenticated(admin), null)).isFalse();
  }

  @Test
  void shouldRejectCustomerEvenWithMfaVerification() {
    var customer = principal(UserRole.CUSTOMER);
    var session = new MockHttpSession();

    AdminMfaSession.markVerified(session, customer);

    assertThat(isGranted(authenticated(customer), session)).isFalse();
  }

  @Test
  void shouldRejectMfaVerificationBelongingToAnotherAdministrator() {
    var firstAdmin = principal(UserRole.ADMIN);
    var secondAdmin = principal(UserRole.ADMIN);
    var session = new MockHttpSession();

    AdminMfaSession.markVerified(session, firstAdmin);

    assertThat(isGranted(authenticated(secondAdmin), session)).isFalse();
  }

  @Test
  void shouldRejectVerificationAfterCredentialsChange() {
    var account = account(UserRole.ADMIN);
    var session = new MockHttpSession();

    AdminMfaSession.markVerified(session, new AccountPrincipal(account));

    account.changePasswordHash("updated-test-password-hash");

    var updatedAdmin = new AccountPrincipal(account);

    assertThat(isGranted(authenticated(updatedAdmin), session)).isFalse();
  }

  @Test
  void shouldRejectAdministratorAfterMfaVerificationIsCleared() {
    var admin = principal(UserRole.ADMIN);
    var session = new MockHttpSession();

    AdminMfaSession.markVerified(session, admin);
    AdminMfaSession.clear(session);

    assertThat(isGranted(authenticated(admin), session)).isFalse();
  }

  @Test
  void shouldRejectUnauthenticatedAdministratorWithVerifiedMfa() {
    var admin = principal(UserRole.ADMIN);
    var session = new MockHttpSession();

    AdminMfaSession.markVerified(session, admin);

    var authentication = UsernamePasswordAuthenticationToken.authenticated(
      admin,
      null,
      admin.getAuthorities()
    );

    authentication.setAuthenticated(false);

    assertThat(isGranted(authentication, session)).isFalse();
  }

  @Test
  void shouldRejectAdministratorWithUnsupportedPrincipalType() {
    var authentication = UsernamePasswordAuthenticationToken.authenticated(
      "admin@example.com",
      null,
      List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
    );

    assertThat(isGranted(authentication, new MockHttpSession())).isFalse();
  }

  private boolean isGranted(
    Authentication authentication,
    MockHttpSession session
  ) {
    var request = new MockHttpServletRequest(
      "GET", "/api/admin/security-check"
    );

    if (session != null) {
      request.setSession(session);
    }

    var context = new RequestAuthorizationContext(request);
    var decision = access.authorize(() -> authentication, context);

    assertThat(decision).isNotNull();

    return decision.isGranted();
  }

  private static Authentication authenticated(AccountPrincipal principal) {
    return UsernamePasswordAuthenticationToken.authenticated(
      principal,
      null,
      principal.getAuthorities()
    );
  }

  private static AccountPrincipal principal(UserRole role) {
    return new AccountPrincipal(account(role));
  }

  private static UserAccount account(UserRole role) {
    var account = new UserAccount(
      UUID.randomUUID() + "@example.com",
      "unused-test-password-hash",
      role
    );

    ReflectionTestUtils.setField(account, "id", UUID.randomUUID());

    return account;
  }
}
