package pl.lilimi.order.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.domain.OrderContact;
import pl.lilimi.order.domain.OrderDelivery;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class OrderSubmissionRepositoryTest {

  @Autowired
  private OrderSubmissionRepository submissions;

  @Autowired
  private OrderRepository orders;

  @Autowired
  private JdbcTemplate jdbc;

  @Test
  void shouldAllowOnlyGuestWhoOwnsSubmittedOrder() {
    var order = orders.saveAndFlush(new Order(
      "pl",
      new OrderContact("Test Customer", "customer@example.com", null),
      OrderDelivery.digital(),
      2900,
      0
    ));

    UUID owner = UUID.randomUUID();
    UUID key = UUID.randomUUID();

    submissions.reserve(key, "a".repeat(64), 2, owner);
    submissions.attachOrder(key, order.getId());

    assertThat(submissions.belongsToGuest(order.getId(), owner)).isTrue();
    assertThat(submissions.belongsToGuest(order.getId(), UUID.randomUUID())).isFalse();
    assertThat(submissions.belongsToGuest(UUID.randomUUID(), owner)).isFalse();
  }

  @Test
  void shouldDefaultToLegacyHashVersion() {
    UUID key = UUID.randomUUID();
    UUID owner = UUID.randomUUID();

    jdbc.update("""
      INSERT INTO order_submissions (
          idempotency_key,
          request_hash,
          guest_owner
      )
      VALUES (?, ?, ?)
      """,
      key,
      "a".repeat(64),
      owner
    );

    var submission = submissions.lock(key);

    assertThat(submission.hashVersion()).isEqualTo(1);
  }

  @Test
  void shouldStoreExplicitHashVersion() {
    UUID key = UUID.randomUUID();
    UUID owner = UUID.randomUUID();

    submissions.reserve(key, "a".repeat(64), 2, owner);

    var submission = submissions.lock(key);

    assertThat(submission.hashVersion()).isEqualTo(2);
  }
}
