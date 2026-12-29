package pl.lilimi.inquiry.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.inquiry.domain.ProjectInquiry;

import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
  "lilimi.mail.inquiry-confirmation.recipient-limit-per-hour=3"
})
@Import(PostgresTestConfiguration.class)
@Transactional
class InquiryConfirmationRateLimiterTest {

  private static final Instant NOW =
    Instant.parse("2026-12-28T12:00:00Z");

  @Autowired
  private InquiryConfirmationRateLimiter limiter;

  @MockitoBean
  private Clock clock;

  @BeforeEach
  void setUp() {
    when(clock.instant()).thenReturn(NOW);
  }

  @Test
  void shouldAllowThreeConfirmationsAndRejectFourth() {
    var inquiry = inquiry("recipient@example.com");

    assertThat(limiter.tryReserve(inquiry)).isTrue();
    assertThat(limiter.tryReserve(inquiry)).isTrue();
    assertThat(limiter.tryReserve(inquiry)).isTrue();
    assertThat(limiter.tryReserve(inquiry)).isFalse();
  }

  @Test
  void shouldKeepSeparateLimitsForDifferentRecipients() {
    var first = inquiry("first@example.com");
    var second = inquiry("second@example.com");

    exhaustLimit(first);

    assertThat(limiter.tryReserve(first)).isFalse();
    assertThat(limiter.tryReserve(second)).isTrue();
  }

  @Test
  void shouldShareLimitForNormalizedEmailAddresses() {
    exhaustLimit(inquiry("recipient@example.com"));

    assertThat(limiter.tryReserve(
      inquiry("  RECIPIENT@EXAMPLE.COM  ")
    )).isFalse();
  }

  @Test
  void shouldRejectRequestImmediatelyBeforeWindowExpires() {
    var inquiry = inquiry("recipient@example.com");

    exhaustLimit(inquiry);

    when(clock.instant()).thenReturn(NOW.plusSeconds(3599));

    assertThat(limiter.tryReserve(inquiry)).isFalse();
  }

  @Test
  void shouldAllowRequestWhenWindowExpires() {
    var inquiry = inquiry("recipient@example.com");

    exhaustLimit(inquiry);

    when(clock.instant()).thenReturn(NOW.plusSeconds(3600));

    assertThat(limiter.tryReserve(inquiry)).isTrue();
  }

  @Test
  void shouldNotExtendWindowAfterRejectedRequest() {
    var inquiry = inquiry("recipient@example.com");

    exhaustLimit(inquiry);

    when(clock.instant()).thenReturn(NOW.plusSeconds(1800));

    assertThat(limiter.tryReserve(inquiry)).isFalse();

    when(clock.instant()).thenReturn(NOW.plusSeconds(3600));

    assertThat(limiter.tryReserve(inquiry)).isTrue();
  }

  private void exhaustLimit(ProjectInquiry inquiry) {
    for (int attempt = 0; attempt < 3; attempt++) {
      assertThat(limiter.tryReserve(inquiry)).isTrue();
    }
  }

  private ProjectInquiry inquiry(String email) {
    return new ProjectInquiry(
      "pl",
      "Anna Kowalska",
      email,
      "website",
      "Example project inquiry.",
      null,
      null
    );
  }
}
