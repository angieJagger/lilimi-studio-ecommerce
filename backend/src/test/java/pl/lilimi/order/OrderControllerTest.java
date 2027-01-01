package pl.lilimi.order;

import static pl.lilimi.security.VerifiedAdminRequests.verifiedAdmin;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import pl.lilimi.DigitalPackageTestData;
import pl.lilimi.PostgresTestConfiguration;
import pl.lilimi.catalog.ProductRepository;
import pl.lilimi.order.api.CreateOrderRequest;
import pl.lilimi.order.application.OrderStockReservationService;
import pl.lilimi.order.domain.OrderItem;
import pl.lilimi.order.persistence.OrderItemRepository;
import pl.lilimi.payment.domain.PaymentAttempt;
import pl.lilimi.payment.persistence.PaymentAttemptRepository;
import pl.lilimi.order.persistence.OrderRepository;
import pl.lilimi.auth.domain.UserAccount;
import pl.lilimi.auth.domain.UserRole;
import pl.lilimi.auth.persistence.UserAccountRepository;
import pl.lilimi.security.turnstile.TurnstileVerifier;
import pl.lilimi.security.turnstile.TurnstileRejectedException;


import tools.jackson.databind.json.JsonMapper;


import java.time.Instant;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;


@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class OrderControllerTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private OrderRepository orderRepository;

  @Autowired
  private ProductRepository productRepository;

  @Autowired
  private OrderItemRepository orderItemRepository;

  @Autowired
  private UserAccountRepository accountRepository;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private OrderStockReservationService stockReservations;

  @Autowired
  private PaymentAttemptRepository paymentAttempts;

  @MockitoBean
  private TurnstileVerifier turnstileVerifier;

  @BeforeEach
  void prepareDigitalPackage() {
    DigitalPackageTestData.currentPackageId(
      jdbc,
      "pattern-001"
    );
  }

  @Test
  void shouldCreateDigitalOrder() throws Exception {
    var result = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "customer@example.com",
          """
          {"kind": "digital"}
          """
        )))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").isNotEmpty())
      .andExpect(jsonPath("$.createdAt").isNotEmpty())
      .andExpect(jsonPath("$.status").value("new"))
      .andExpect(jsonPath("$.currency").value("PLN"))
      .andExpect(jsonPath("$.subtotalInGrosz").value(2900))
      .andExpect(jsonPath("$.deliveryPriceInGrosz").value(0))
      .andExpect(jsonPath("$.totalInGrosz").value(2900))
      .andReturn();

    var json = JsonMapper.builder().build()
      .readTree(result.getResponse().getContentAsString());

    var orderId = UUID.fromString(json.required("id").asString());

    var savedOrder = orderRepository.findById(orderId).orElseThrow();
    assertThat(savedOrder.getCustomerAccountId()).isNull();

    var items = orderItemRepository
      .findByOrder_IdOrderByPositionAsc(orderId);

    assertThat(items).hasSize(1);
    assertThat(items.getFirst().getProductId())
      .isEqualTo("pattern-001");
  }

  @Test
  void shouldRejectChangedTotalBeforeSavingOrder() throws Exception {
    long before = orderRepository.count();
    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .header("X-Expected-Total-In-Grosz", "2800")
        .contentType(MediaType.APPLICATION_JSON)
        .content(request("pattern-001", "customer@example.com", "{\"kind\":\"digital\"}")))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("ORDER_PRICE_CHANGED"))
      .andExpect(jsonPath("$.totalInGrosz").value(2900));

    assertThat(orderRepository.count()).isEqualTo(before);
  }

  @Test
  void shouldReturnExistingOrderOnRetryWithoutRepricingIt() throws Exception {
    var key = UUID.randomUUID().toString();
    var body = request("pattern-001", "customer@example.com", "{\"kind\":\"digital\"}");
    var result = mockMvc.perform(post("/api/orders").with(csrf())
        .header("Idempotency-Key", key)
        .header("X-Expected-Total-In-Grosz", "2900")
        .contentType(MediaType.APPLICATION_JSON).content(body))
      .andExpect(status().isCreated())
      .andReturn();
    var id = JsonMapper.builder().build().readTree(result.getResponse().getContentAsString())
      .required("id").asString();

    mockMvc.perform(post("/api/orders")
        .cookie(requireSessionCookie(result.getResponse()))
        .with(csrf())
        .header("Idempotency-Key", key)
        .header("X-Expected-Total-In-Grosz", "3100")
        .contentType(MediaType.APPLICATION_JSON).content(body))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(id))
      .andExpect(jsonPath("$.totalInGrosz").value(2900));

    mockMvc.perform(get("/api/orders/{id}/guest-payment", id))
      .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturnConflictForUnavailableProduct() throws Exception {
    long ordersBefore = orderRepository.count();

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "missing-product",
          "customer@example.com",
          """
          {"kind": "digital"}
          """
        )))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code")
        .value("ORDER_PRODUCT_UNAVAILABLE"))
      .andExpect(jsonPath("$.productId").value("missing-product"));

    assertThat(orderRepository.count()).isEqualTo(ordersBefore);
  }

  @Test
  void shouldReturnValidationErrorForInvalidEmail() throws Exception {
    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "invalid-email",
          """
          {"kind": "digital"}
          """
        )))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.code")
        .value("ORDER_VALIDATION_FAILED"))
      .andExpect(jsonPath("$.fields")
        .value(hasItem("contact.email")));
  }

  @Test
  void shouldRejectCourierForDigitalOnlyOrder() throws Exception {
    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "customer@example.com",
          """
          {
            "kind": "courier",
            "methodId": "dhl-courier",
            "address": {
              "addressLine1": "Testowa 10",
              "postalCode": "65-001",
              "city": "Zielona Góra",
              "countryCode": "PL"
            }
          }
          """
        )))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.code")
        .value("ORDER_DELIVERY_INVALID"));
  }

  @Test
  void shouldRejectUnknownDeliveryKind() throws Exception {
    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "customer@example.com",
          """
          {"kind": "unknown"}
          """
        )))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.code")
        .value("ORDER_REQUEST_INVALID"));
  }

  @Test
  void shouldRejectSameKeyUsedForDifferentOrderData() throws Exception {
    var key = UUID.randomUUID().toString();

    long ordersBefore = orderRepository.count();
    long itemsBefore = orderItemRepository.count();

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "customer@example.com",
          """
          {"kind": "digital"}
          """
        )))
      .andExpect(status().isCreated());

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "different@example.com",
          """
          {"kind": "digital"}
          """
        )))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code")
        .value("ORDER_SUBMISSION_CONFLICT"));

    assertThat(orderRepository.count()).isEqualTo(ordersBefore + 1);
    assertThat(orderItemRepository.count()).isEqualTo(itemsBefore + 1);
  }

  private Cookie requireSessionCookie(MockHttpServletResponse response) {
    var cookie = response.getCookie("JSESSIONID");

    assertThat(cookie)
      .as("Expected a session cookie after order submission")
      .isNotNull();

    return cookie;
  }

  private String request(
    String productId,
    String email,
    String delivery
  ) {
    return """
            {
              "language": "pl",
              "contact": {
                "fullName": "Test Customer",
                "email": "%s"
              },
              "delivery": %s,
              "items": [
                {
                  "kind": "digital",
                  "productId": "%s",
                  "quantity": 1
                }
              ]
            }
            """.formatted(email, delivery, productId);
  }

  @Test
  void shouldRejectProductQuantityLimitExceededAcrossVariants()
    throws Exception {

    var created = createPhysicalProductWithOptions();
    var productId = JsonMapper.builder().build()
      .readTree(created.getContentAsString())
      .required("id").asString();

    var product = productRepository.findById(productId).orElseThrow();
    product.changeMaxOrderQuantity(80);
    productRepository.saveAndFlush(product);

    submitRejectedPhysicalOrder(productId, 40, 41)
      .andExpect(jsonPath("$.code")
        .value("ORDER_PRODUCT_QUANTITY_LIMIT"))
      .andExpect(jsonPath("$.productId").value(productId))
      .andExpect(jsonPath("$.maxQuantity").value(80))
      .andExpect(jsonPath("$.requestedQuantity").value(81));
  }

  @Test
  void shouldRejectTotalQuantityLimitBeforeProductAndStockLimits()
    throws Exception {

    var created = createPhysicalProductWithOptions();
    var productId = JsonMapper.builder().build()
      .readTree(created.getContentAsString())
      .required("id").asString();

    submitRejectedPhysicalOrder(productId, 250, 251)
      .andExpect(jsonPath("$.code")
        .value("ORDER_TOTAL_QUANTITY_LIMIT"))
      .andExpect(jsonPath("$.maxQuantity").value(500))
      .andExpect(jsonPath("$.requestedQuantity").value(501))
      .andExpect(jsonPath("$.productId").doesNotExist());
  }

  private ResultActions submitRejectedPhysicalOrder(
    String productId,
    int firstQuantity,
    int secondQuantity
  ) throws Exception {

    long ordersBefore = orderRepository.count();
    long itemsBefore = orderItemRepository.count();
    long paymentsBefore = paymentAttempts.count();

    var body = """
    {
      "language": "en",
      "contact": {
        "fullName": "Test Customer",
        "email": "customer@example.com"
      },
      "delivery": {
        "kind": "courier",
        "methodId": "dpd-courier",
        "address": {
          "addressLine1": "Testowa 10",
          "postalCode": "65-001",
          "city": "Zielona Góra",
          "countryCode": "PL"
        }
      },
      "items": [
        {
          "kind": "physical",
          "productId": "%s",
          "options": {"Color": "Green", "Size": "S"},
          "quantity": %d
        },
        {
          "kind": "physical",
          "productId": "%s",
          "options": {"Color": "Green", "Size": "M"},
          "quantity": %d
        }
      ]
    }
    """.formatted(productId, firstQuantity, productId, secondQuantity);

    var result = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().is(422))
      .andExpect(jsonPath("$.status").value(422));

    orderRepository.flush();

    assertThat(orderRepository.count()).isEqualTo(ordersBefore);
    assertThat(orderItemRepository.count()).isEqualTo(itemsBefore);
    assertThat(paymentAttempts.count()).isEqualTo(paymentsBefore);

    assertThat(jdbc.queryForObject(
      "SELECT stock_quantity FROM products WHERE id = ?",
      Integer.class,
      productId
    )).isEqualTo(120);

    return result;
  }

  @Test
  void shouldApplyDefaultQuantityLimitWhenStockIsHigher()
    throws Exception {

    createPhysicalProductWithOptions();

    assertQuantityLimit("breloczek-testowy", 100);
  }

  @Test
  void shouldApplyIndividualQuantityLimitWhenStockIsHigher()
    throws Exception {

    var created = createPhysicalProductWithOptions();
    var productId = JsonMapper.builder().build()
      .readTree(created.getContentAsString())
      .required("id").asString();

    var product = productRepository.findById(productId).orElseThrow();
    product.changeMaxOrderQuantity(30);
    productRepository.saveAndFlush(product);

    assertQuantityLimit("breloczek-testowy", 30);
  }

  @Test
  void shouldLimitDigitalProductQuantityToOne()
    throws Exception {

    assertQuantityLimit("forest-dragon", 1);
  }

  private UUID prepareGarmentVariantWithQuantityLimit(
    int productLimit
  ) throws Exception {

    record VariantSnapshot(
      UUID id,
      long variantVersion,
      long stockVersion
    ) {
    }

    var product = productRepository.findById("embroidered-002")
      .orElseThrow();

    product.changeMaxOrderQuantity(productLimit);
    productRepository.saveAndFlush(product);

    var variant = jdbc.queryForObject("""
        SELECT
          v.id,
          v.version AS variant_version,
          s.version AS stock_version
        FROM garment_variants v
        JOIN garment_stock s ON s.id = v.stock_id
        WHERE v.product_id = 'embroidered-002'
          AND v.pattern_id = 'pattern-001'
          AND v.fit = 'men'
          AND v.size = 'M'
          AND v.color = 'black'
          AND v.embroidery_option_id = 'large-back'
        """,
      (rs, _) -> new VariantSnapshot(
        rs.getObject("id", UUID.class),
        rs.getLong("variant_version"),
        rs.getLong("stock_version")
      )
    );

    assertThat(variant).isNotNull();

    mockMvc.perform(patch(
        "/api/admin/products/embroidered-002/variants/{id}",
        variant.id())
        .with(verifiedAdmin("admin@example.com"))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {
            "priceInGrosz": 16900,
            "stockQuantity": 10,
            "active": true,
            "expectedVersion": %d,
            "expectedStockVersion": %d
          }
          """.formatted(
          variant.variantVersion(),
          variant.stockVersion()
        )))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.stockQuantity").value(10));

    return variant.id();
  }

  @Test
  void shouldApplyProductQuantityLimitWhenVariantStockIsHigher()
    throws Exception {
    var variantId = prepareGarmentVariantWithQuantityLimit(1);

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "1")
        .param("variantId", variantId.toString()))
      .andExpect(status().isNoContent());

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "2")
        .param("variantId", variantId.toString()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.maxQuantity").value(1))
      .andExpect(jsonPath("$.reason").value("PRODUCT_LIMIT"));
  }

  @ParameterizedTest
  @CsvSource({
    "30, 25, 6, 5, PRODUCT_LIMIT",
    "30, 29, 2, 1, PRODUCT_LIMIT",
    "30, 30, 1, 0, PRODUCT_LIMIT",
    "30, 35, 1, 0, PRODUCT_LIMIT",
    "30, 5, 11, 10, INSUFFICIENT_STOCK",
    "5, 0, 6, 5, PRODUCT_LIMIT",
    "30, 20, 11, 10, INSUFFICIENT_STOCK"
  })
  void shouldRespectOtherStockQuantitiesWhenCheckingVariantAvailability(
    int productLimit,
    long otherStockQuantity,
    long requestedQuantity,
    int expectedLimit,
    String expectedReason
  ) throws Exception {

    var variantId = prepareGarmentVariantWithQuantityLimit(productLimit);

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", Long.toString(requestedQuantity))
        .param("variantId", variantId.toString())
        .param("otherStockQuantity", Long.toString(otherStockQuantity)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.maxQuantity").value(expectedLimit))
      .andExpect(jsonPath("$.reason").value(expectedReason));
  }

  @Test
  void shouldAllowExactRemainingProductQuantityAcrossVariants()
    throws Exception {

    var variantId = prepareGarmentVariantWithQuantityLimit(30);

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "5")
        .param("variantId", variantId.toString())
        .param("otherStockQuantity", "25"))
      .andExpect(status().isNoContent());
  }

  @Test
  void shouldRejectNegativeOtherStockQuantity()
    throws Exception {

    var variantId = prepareGarmentVariantWithQuantityLimit(30);

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "1")
        .param("variantId", variantId.toString())
        .param("otherStockQuantity", "-1"))
      .andExpect(status().isBadRequest());
  }

  @Test
  void shouldRejectOtherStockQuantityWithoutVariantIdentifier()
    throws Exception {

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "1")
        .param("otherStockQuantity", "5"))
      .andExpect(status().isBadRequest());
  }

  private void assertQuantityLimit(String slug, int expectedLimit)
    throws Exception {

    mockMvc.perform(get("/api/products/{slug}/quantity-check", slug)
        .param("quantity", Integer.toString(expectedLimit)))
      .andExpect(status().isNoContent());

    mockMvc.perform(get("/api/products/{slug}/quantity-check", slug)
        .param("quantity", Integer.toString(expectedLimit + 1)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.maxQuantity").value(expectedLimit))
      .andExpect(jsonPath("$.reason").value("PRODUCT_LIMIT"));
  }

  private MockHttpServletResponse createPhysicalProductWithOptions()
    throws Exception {

    return mockMvc.perform(multipart("/api/admin/products")
        .with(verifiedAdmin("admin@example.com"))
        .with(csrf())
        .file(new MockMultipartFile("metadata", "", "application/json", """
        {
          "productType": "physical",
          "stockQuantity": 120,
          "pl": {"name": "Breloczek testowy", "description": "Breloczek."},
          "en": {"name": "Test keyring", "description": "A keyring."},
          "physicalConfiguration": {
            "priceInGrosz": 2490,
            "variantAttributes": [
              {"name":"Color", "values":["Green","Black"]},
              {"name":"Size", "values":["S","M"]}
            ]
          }
        }
        """.getBytes(java.nio.charset.StandardCharsets.UTF_8))))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.active").value(true))
      .andReturn().getResponse();
  }

  @Test
  void shouldPublishAndSellPhysicalProductWithSelectedOptions() throws Exception {
    var created = createPhysicalProductWithOptions();
    var productLocation = created.getHeader("Location");

    assertThat(productLocation)
      .as("Expected a Location header after product creation")
      .isNotBlank();
    var mapper = JsonMapper.builder().build();
    var productId = mapper.readTree(created.getContentAsString()).required("id").asString();

    var product = productRepository.findById(productId).orElseThrow();
    product.changeMaxOrderQuantity(150);
    productRepository.saveAndFlush(product);

    mockMvc.perform(get("/api/products/breloczek-testowy"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.priceInGrosz").value(2490))
      .andExpect(jsonPath("$.variantAttributes[0].values[0]").value("Green"));

    mockMvc.perform(get("/api/products/breloczek-testowy/quantity-check").param("quantity", "1"))
      .andExpect(status().isNoContent());
    mockMvc.perform(get("/api/products/breloczek-testowy/quantity-check").param("quantity", "121"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.maxQuantity").value(120))
      .andExpect(jsonPath("$.reason").value("INSUFFICIENT_STOCK"));

    var body = """
      {
        "language": "en",
        "contact": {"fullName": "Test Customer", "email": "customer@example.com"},
        "delivery": {
          "kind": "courier", "methodId": "dpd-courier",
          "address": {"addressLine1": "Testowa 10", "postalCode": "65-001", "city": "Zielona Góra", "countryCode": "PL"}
        },
        "items": [
          {"kind": "physical", "productId": "%s", "options": {"Color": "Green", "Size": "M"}, "quantity": 120}
        ]
      }
      """.formatted(productId);
    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body.replace("Green", "Blue")))
      .andExpect(status().isConflict());

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body.replace("\"quantity\": 120", "\"quantity\": 121")))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("ORDER_STOCK_LIMIT"))
      .andExpect(jsonPath("$.maxQuantity").value(120));

    var orderKey = UUID.randomUUID().toString();

    var submission = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", orderKey)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.subtotalInGrosz").value(298800))
      .andExpect(jsonPath("$.deliveryPriceInGrosz").value(1200))
      .andExpect(jsonPath("$.totalInGrosz").value(300000))
      .andReturn();

    var response = submission.getResponse();

    var orderId = UUID.fromString(mapper.readTree(response.getContentAsString()).required("id").asString());

    var reorderedBody = body.replace(
      "{\"Color\": \"Green\", \"Size\": \"M\"}",
      "{\"Size\": \"M\", \"Color\": \"Green\"}"
    );

    assertThat(reorderedBody).isNotEqualTo(body);

    mockMvc.perform(post("/api/orders")
        .cookie(requireSessionCookie(submission.getResponse()))
        .with(csrf())
        .header("Idempotency-Key", orderKey)
        .contentType(MediaType.APPLICATION_JSON)
        .content(reorderedBody))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(orderId.toString()));

    mockMvc.perform(post("/api/orders")
        .cookie(requireSessionCookie(submission.getResponse()))
        .with(csrf())
        .header("Idempotency-Key", orderKey)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(orderId.toString()));

    assertThat(jdbc.queryForObject(
      "SELECT stock_quantity FROM products WHERE id = ?",
      Integer.class,
      productId
    )).isZero();

    var changedBody = body.replace(
      "\"Size\": \"M\"",
      "\"Size\": \"S\""
    );

    assertThat(changedBody).isNotEqualTo(body);

    mockMvc.perform(post("/api/orders")
        .cookie(requireSessionCookie(submission.getResponse()))
        .with(csrf())
        .header("Idempotency-Key", orderKey)
        .contentType(MediaType.APPLICATION_JSON)
        .content(changedBody))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("ORDER_SUBMISSION_CONFLICT"));

    assertThat(jdbc.queryForObject(
      "SELECT physical_options FROM order_items WHERE order_id = ?", String.class, orderId
    )).contains("Color: Green", "Size: M");

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isConflict());

    mockMvc.perform(get("/api/products/breloczek-testowy"))
      .andExpect(status().isNotFound());

    mockMvc.perform(patch("/api/admin/orders/" + orderId + "/status")
        .with(verifiedAdmin("admin@example.com"))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"status": "cancelled", "expectedVersion": 0}
          """))
      .andExpect(status().isOk());

    mockMvc.perform(get(productLocation)
        .with(verifiedAdmin("admin@example.com")))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.stockQuantity").value(120))
      .andExpect(jsonPath("$.active").value(true));

    mockMvc.perform(get("/api/products/breloczek-testowy"))
      .andExpect(status().isOk());

    var secondOrder = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andReturn().getResponse();
    var secondOrderId = UUID.fromString(mapper.readTree(secondOrder.getContentAsString()).required("id").asString());

    var now = Instant.now();
    var attempt = new PaymentAttempt(secondOrderId, UUID.randomUUID(), 300000, "PLN", false, now);
    attempt.attachCheckoutSession("cs_test_stock_reservation", now.plusSeconds(1800));
    attempt = paymentAttempts.saveAndFlush(attempt);

    assertThat(orderRepository.findDueStockReservationOrderIds(now.minusSeconds(3600)))
      .doesNotContain(secondOrderId);
    assertThat(orderRepository.findDueStockReservationOrderIds(now)).contains(secondOrderId);

    stockReservations.processDueOrder(secondOrderId, now);
    orderRepository.flush();

    var expiringOrder = orderRepository.findById(secondOrderId).orElseThrow();
    assertThat(expiringOrder.getStatus().getValue()).isEqualTo("new");
    assertThat(expiringOrder.isReservationExpirationRequested()).isTrue();
    mockMvc.perform(get("/api/products/breloczek-testowy"))
      .andExpect(status().isNotFound());

    assertThat(orderRepository.findDueStockReservationOrderIds(now)).doesNotContain(secondOrderId);
    attempt.markExpired("cs_test_stock_reservation");
    paymentAttempts.flush();
    assertThat(orderRepository.findDueStockReservationOrderIds(now)).contains(secondOrderId);

    stockReservations.processDueOrder(secondOrderId, now);
    stockReservations.processDueOrder(secondOrderId, now);
    orderRepository.flush();

    assertThat(orderRepository.findDueStockReservationOrderIds(now)).doesNotContain(secondOrderId);
    mockMvc.perform(get(productLocation)
        .with(verifiedAdmin("admin@example.com")))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.stockQuantity").value(120));
    mockMvc.perform(get("/api/products/breloczek-testowy"))
      .andExpect(status().isOk());
  }

  @Test
  void shouldReuseOrderCreatedWithLegacyHashVersion() throws Exception {
    var created = createPhysicalProductWithOptions();
    var mapper = JsonMapper.builder().build();
    var productId = mapper.readTree(created.getContentAsString())
      .required("id").asString();

    var orderKey = UUID.randomUUID();

    var body = """
    {
      "language": "en",
      "contact": {
        "fullName": "Test Customer",
        "email": "customer@example.com"
      },
      "delivery": {
        "kind": "courier",
        "methodId": "dpd-courier",
        "address": {
          "addressLine1": "Testowa 10",
          "postalCode": "65-001",
          "city": "Zielona Góra",
          "countryCode": "PL"
        }
      },
      "items": [
        {
          "kind": "physical",
          "productId": "%s",
          "options": {
            "Size": "M",
            "Color": "Green"
          },
          "quantity": 1
        }
      ]
    }
    """.formatted(productId);

    var submission = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", orderKey.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andReturn();

    var orderId = mapper.readTree(
      submission.getResponse().getContentAsString()
    ).required("id").asString();

    var request = mapper.readValue(body, CreateOrderRequest.class);

    var legacyHash = HexFormat.of().formatHex(
      MessageDigest.getInstance("SHA-256")
        .digest(mapper.writeValueAsBytes(request))
    );

    var currentHash = jdbc.queryForObject(
      "SELECT request_hash FROM order_submissions WHERE idempotency_key = ?",
      String.class,
      orderKey
    );

    assertThat(currentHash).isNotNull().isNotEqualTo(legacyHash);

    int updated = jdbc.update("""
      UPDATE order_submissions
      SET request_hash = ?, hash_version = 1
      WHERE idempotency_key = ?
        AND hash_version = 2
      """,
      legacyHash,
      orderKey
    );

    assertThat(updated).isEqualTo(1);

    mockMvc.perform(post("/api/orders")
        .cookie(requireSessionCookie(submission.getResponse()))
        .with(csrf())
        .header("Idempotency-Key", orderKey.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(orderId));

    assertThat(jdbc.queryForObject(
      "SELECT stock_quantity FROM products WHERE id = ?",
      Integer.class,
      productId
    )).isEqualTo(119);
  }

  @Test
  void shouldCreateMixedOrderWithCourierDelivery() throws Exception {
    var variantId = jdbc.queryForObject("""
      SELECT id FROM garment_variants
      WHERE product_id = 'embroidered-002' AND pattern_id = 'pattern-001'
        AND fit = 'men' AND size = 'M' AND color = 'black'
        AND embroidery_option_id = 'large-back'
      """, UUID.class);

    assertThat(variantId)
      .as("Expected the seeded garment variant to exist")
      .isNotNull();

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "2").param("variantId", variantId.toString()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.maxQuantity").value(1))
      .andExpect(jsonPath("$.reason").value("INSUFFICIENT_STOCK"));

    mockMvc.perform(patch("/api/admin/products/embroidered-002/variants/{id}", variantId)
        .with(verifiedAdmin("admin@example.com"))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
        {"priceInGrosz": 16900, "stockQuantity": 2, "active": true, "expectedVersion": 0, "expectedStockVersion": 0}
          """))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.stockQuantity").value(2));



    var body = """
        {
          "language": "en",
          "contact": {
            "fullName": "Test Customer",
            "email": "customer@example.com"
          },
          "delivery": {
            "kind": "courier",
            "methodId": "dpd-courier",
            "address": {
              "addressLine1": "Testowa 10",
              "postalCode": "65-001",
              "city": "Zielona Góra",
              "countryCode": "PL"
            }
          },
          "items": [
            {
              "kind": "digital",
              "productId": "pattern-001",
              "quantity": 1
            },
            {
              "kind": "sweatshirt",
              "productId": "embroidered-002",
              "patternId": "pattern-001",
              "configuration": {
                "fit": "men",
                "size": "M",
                "color": "black",
                "embroideryOptionId": "large-back"
              },
              "quantity": 2
            }
          ]
        }
        """;

    var result = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.status").value("new"))
      .andExpect(jsonPath("$.subtotalInGrosz").value(36700))
      .andExpect(jsonPath("$.deliveryPriceInGrosz").value(1200))
      .andExpect(jsonPath("$.totalInGrosz").value(37900))
      .andReturn();

    var json = JsonMapper.builder().build()
      .readTree(result.getResponse().getContentAsString());

    var orderId = UUID.fromString(json.required("id").asString());

    var savedOrder = orderRepository.findById(orderId)
      .orElseThrow();

    assertThat(savedOrder.getDelivery().getMethodId())
      .isEqualTo("dpd-courier");

    var items = orderItemRepository
      .findByOrder_IdOrderByPositionAsc(orderId);

    assertThat(items)
      .extracting(OrderItem::getPosition)
      .containsExactly(1, 2);

    var sweatshirt = items.get(1);

    assertThat(sweatshirt.getKind()).isEqualTo("sweatshirt");
    assertThat(sweatshirt.getEmbroideryOptionId())
      .isEqualTo("large-back");
    assertThat(sweatshirt.getQuantity()).isEqualTo(2);
    assertThat(sweatshirt.getUnitPriceInGrosz()).isEqualTo(16900);
    assertThat(sweatshirt.getLineTotalInGrosz()).isEqualTo(33800);
    assertThat(sweatshirt.getReservedVariantId()).isEqualTo(variantId);

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "1").param("variantId", variantId.toString()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.maxQuantity").value(0))
      .andExpect(jsonPath("$.reason").value("INSUFFICIENT_STOCK"));

    var variantVersion = jdbc.queryForObject("SELECT version FROM garment_variants WHERE id = ?", Long.class, variantId);

    assertThat(variantVersion)
      .as("Expected the garment variant version to exist")
      .isNotNull();

    mockMvc.perform(delete("/api/admin/products/embroidered-002/variants/{id}", variantId)
        .param("expectedVersion", Long.toString(variantVersion))
        .with(verifiedAdmin("admin@example.com")).with(csrf()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.archived").value(true));

    mockMvc.perform(patch("/api/admin/orders/" + orderId + "/status")
        .with(verifiedAdmin("admin@example.com"))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"status": "cancelled", "expectedVersion": 0}
          """))
      .andExpect(status().isOk());

    mockMvc.perform(get("/api/products/embroidered-sweatshirt/quantity-check")
        .param("quantity", "3").param("variantId", variantId.toString()))
      .andExpect(status().isNotFound());
    orderRepository.flush();
    assertThat(jdbc.queryForObject(
      "SELECT s.quantity FROM garment_stock s JOIN garment_variants v ON v.stock_id = s.id WHERE v.id = ? AND v.archived = true AND v.active = false",
      Integer.class, variantId
    )).isEqualTo(2);
  }

  @Test
  void shouldReturnSameOrderForRepeatedSubmission() throws Exception {
    var key = UUID.randomUUID().toString();

    var body = request(
      "pattern-001",
      "customer@example.com",
      """
      {"kind": "digital"}
      """
    );

    long ordersBefore = orderRepository.count();
    long itemsBefore = orderItemRepository.count();

    var first = mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", key)
        .header("X-Turnstile-Token", "test-checkout-token")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andReturn();

    var second = mockMvc.perform(post("/api/orders")
        .cookie(requireSessionCookie(first.getResponse()))
        .with(csrf())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andReturn();

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("ORDER_SUBMISSION_CONFLICT"));

    var mapper = JsonMapper.builder().build();

    var firstResponse = mapper.readTree(
      first.getResponse().getContentAsString()
    );

    var secondResponse = mapper.readTree(
      second.getResponse().getContentAsString()
    );

    assertThat(secondResponse).isEqualTo(firstResponse);
    assertThat(orderRepository.count()).isEqualTo(ordersBefore + 1);
    assertThat(orderItemRepository.count()).isEqualTo(itemsBefore + 1);

    verify(turnstileVerifier).verify("test-checkout-token", "checkout");
    verifyNoMoreInteractions(turnstileVerifier);
  }

  @Test
  void shouldRejectGuestOrderWhenTurnstileRejectsToken() throws Exception {
    String token = "rejected-checkout-token";
    doThrow(new TurnstileRejectedException())
      .when(turnstileVerifier).verify(token, "checkout");

    long ordersBefore = orderRepository.count();

    var body = request(
      "pattern-001",
      "customer@example.com",
      """
      {"kind": "digital"}
      """
    );

    mockMvc.perform(post("/api/orders")
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .header("X-Turnstile-Token", token)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code").value("TURNSTILE_REJECTED"));

    verify(turnstileVerifier).verify(token, "checkout");
    assertThat(orderRepository.count()).isEqualTo(ordersBefore);
  }

  @Test
  void shouldAssignOrderToAuthenticatedAccount() throws Exception {
    var account = accountRepository.saveAndFlush(new UserAccount(
      "order-owner@example.com",
      "{noop}unused-test-password",
      UserRole.CUSTOMER
    ));

    var result = mockMvc.perform(post("/api/orders")
        .with(user(account.getEmail()).roles("CUSTOMER"))
        .with(csrf())
        .header("Idempotency-Key", UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(request(
          "pattern-001",
          "different-contact@example.com",
          """
          {"kind": "digital"}
          """
        )))
      .andExpect(status().isCreated())
      .andReturn();

    var response = JsonMapper.builder().build()
      .readTree(result.getResponse().getContentAsString());

    var orderId = UUID.fromString(response.required("id").asString());
    var savedOrder = orderRepository.findById(orderId).orElseThrow();

    assertThat(savedOrder.getCustomerAccountId())
      .isEqualTo(account.getId());
    assertThat(savedOrder.getContact().getEmail())
      .isEqualTo("different-contact@example.com");

    verifyNoInteractions(turnstileVerifier);
  }

  @Test
  void shouldRejectRepeatedSubmissionByDifferentAccount() throws Exception {
    var owner = accountRepository.saveAndFlush(new UserAccount(
      "original-owner@example.com",
      "{noop}unused-test-password",
      UserRole.CUSTOMER
    ));

    var other = accountRepository.saveAndFlush(new UserAccount(
      "other-owner@example.com",
      "{noop}unused-test-password",
      UserRole.CUSTOMER
    ));

    var key = UUID.randomUUID().toString();
    var body = request(
      "pattern-001",
      "contact@example.com",
      """
      {"kind": "digital"}
      """
    );

    long ordersBefore = orderRepository.count();

    var first = mockMvc.perform(post("/api/orders")
        .with(user(owner.getEmail()).roles("CUSTOMER"))
        .with(csrf())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andReturn();

    mockMvc.perform(post("/api/orders")
        .with(user(other.getEmail()).roles("CUSTOMER"))
        .with(csrf())
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("ORDER_SUBMISSION_CONFLICT"));

    var response = JsonMapper.builder().build()
      .readTree(first.getResponse().getContentAsString());

    var orderId = UUID.fromString(response.required("id").asString());
    var savedOrder = orderRepository.findById(orderId).orElseThrow();

    assertThat(orderRepository.count()).isEqualTo(ordersBefore + 1);
    assertThat(savedOrder.getCustomerAccountId()).isEqualTo(owner.getId());
  }
}
