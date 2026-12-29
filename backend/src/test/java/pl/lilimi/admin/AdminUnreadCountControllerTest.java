package pl.lilimi.admin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;
import pl.lilimi.inquiry.domain.ProjectInquiry;
import pl.lilimi.inquiry.persistence.InquiryReadRepository;
import pl.lilimi.inquiry.persistence.ProjectInquiryRepository;
import pl.lilimi.order.domain.Order;
import pl.lilimi.order.domain.OrderContact;
import pl.lilimi.order.domain.OrderDelivery;
import pl.lilimi.order.persistence.OrderReadRepository;
import pl.lilimi.order.persistence.OrderRepository;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pl.lilimi.security.VerifiedAdminRequests.forgedAdminAuthority;
import static pl.lilimi.security.VerifiedAdminRequests.verifiedAdmin;

@SpringBootTest(properties = {
  "lilimi.payments.stripe.enabled=false",
  "lilimi.mail.order-confirmation.enabled=false"
})
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class AdminUnreadCountControllerTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private UserAccountRepository accounts;

  @Autowired
  private OrderRepository orders;

  @Autowired
  private ProjectInquiryRepository inquiries;

  @Autowired
  private OrderReadRepository orderReads;

  @Autowired
  private InquiryReadRepository inquiryReads;

  @Test
  void shouldReturnCurrentAdministratorCountsWithoutMarkingItemsRead()
    throws Exception {

    var administrator = saveAccount(UserRole.ADMIN);
    var anotherAdministrator = saveAccount(UserRole.ADMIN);

    var order = orders.saveAndFlush(
      new Order(
        "pl",
        new OrderContact("Anna Kowalska", "anna@example.com", null),
        OrderDelivery.digital(),
        2900,
        0
      )
    );

    var inquiry = inquiries.saveAndFlush(
      new ProjectInquiry(
        "pl",
        "Anna Kowalska",
        "anna@example.com",
        "website",
        "Proszę o wycenę strony.",
        null,
        null
      )
    );

    long unreadOrders = orderReads.countUnread(administrator.getId());
    long unreadInquiries = inquiryReads.countUnread(administrator.getId());

    // Fetching the counters must not mark anything as read.
    for (int attempt = 0; attempt < 2; attempt++) {
      mockMvc.perform(
          get("/api/admin/unread-counts")
            .with(verifiedAdmin(administrator.getEmail()))
        )
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.orders").value(unreadOrders))
        .andExpect(jsonPath("$.inquiries").value(unreadInquiries));
    }

    orderReads.markRead(administrator.getId(), order.getId());
    inquiryReads.markRead(administrator.getId(), inquiry.getId());

    mockMvc.perform(
        get("/api/admin/unread-counts")
          .with(verifiedAdmin(administrator.getEmail()))
      )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.orders").value(unreadOrders - 1))
      .andExpect(jsonPath("$.inquiries").value(unreadInquiries - 1));

    mockMvc.perform(
        get("/api/admin/unread-counts")
          .with(verifiedAdmin(anotherAdministrator.getEmail()))
      )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.orders").value(unreadOrders))
      .andExpect(jsonPath("$.inquiries").value(unreadInquiries));
  }

  @Test
  void shouldRejectAnonymousUser() throws Exception {
    mockMvc.perform(get("/api/admin/unread-counts"))
      .andExpect(status().isUnauthorized());
  }

  @Test
  void shouldRejectCustomer() throws Exception {
    var customer = saveAccount(UserRole.CUSTOMER);

    mockMvc.perform(
        get("/api/admin/unread-counts")
          .with(user(customer.getEmail()).roles("CUSTOMER"))
      )
      .andExpect(status().isForbidden());
  }

  @Test
  void shouldCheckAdministratorRoleInDatabase() throws Exception {
    var customer = saveAccount(UserRole.CUSTOMER);

    mockMvc.perform(
        get("/api/admin/unread-counts")
          .with(forgedAdminAuthority(customer.getEmail()))
      )
      .andExpect(status().isForbidden());
  }

  private UserAccount saveAccount(UserRole role) {
    return accounts.saveAndFlush(
      new UserAccount(
        UUID.randomUUID() + "@example.com",
        "test-password-hash",
        role
      )
    );
  }
}
