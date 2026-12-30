package pl.lilimi.catalog;

import static pl.lilimi.security.VerifiedAdminRequests.verifiedAdmin;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import pl.lilimi.PostgresTestConfiguration;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class AdminGarmentVariantUpdateControllerTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private GarmentVariantRepository variants;

  @Autowired
  private EntityManager entityManager;

  @Test
  void shouldDeleteOnlyTheSelectedVariantWithoutOrderHistory() throws Exception {
    var variant = firstVariant();
    long countBefore = variants.count();

    mockMvc.perform(delete("/api/admin/products/embroidered-002/variants/{id}", variant.getId())
        .param("expectedVersion", Long.toString(variant.getVersion()))
        .with(verifiedAdmin("admin@example.com")).with(csrf()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.archived").value(false));

    assertThat(variants.findById(variant.getId())).isEmpty();
    assertThat(variants.count()).isEqualTo(countBefore - 1);
  }

  @Test
  void shouldSavePriceAndVisibilityAndIncreaseVersion()
    throws Exception {
    var variant = firstVariant();
    UUID id = variant.getId();
    long originalVersion = variant.getVersion();

    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          id
        )
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content("""
          {
            "priceInGrosz": 18900,
            "active": false,
            "expectedVersion": %d,
            "stockQuantity": 5,
            "expectedStockVersion": %d
          }
          """.formatted(
            originalVersion,
            variant.getStock().getVersion()
          ))
      )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.id").value(id.toString()))
      .andExpect(jsonPath("$.priceInGrosz").value(18900))
      .andExpect(jsonPath("$.active").value(false))
      .andExpect(jsonPath("$.version").value(
        Math.toIntExact(originalVersion + 1)
      ));

    entityManager.clear();

    var saved = variants.findById(id).orElseThrow();

    assertThat(saved.getPriceInGrosz()).isEqualTo(18900);
    assertThat(saved.getStockQuantity()).isEqualTo(5);
    assertThat(saved.isActive()).isFalse();
    assertThat(saved.getVersion()).isEqualTo(originalVersion + 1);
  }

  @Test
  void shouldRejectStaleStockUpdateAfterReservation()
    throws Exception {
    var variant = firstVariant();
    variant.changeStockQuantity(10);

    entityManager.flush();
    entityManager.clear();

    var displayed = variants.findById(variant.getId()).orElseThrow();

    UUID id = displayed.getId();
    long displayedVersion = displayed.getVersion();
    long displayedStockVersion = displayed.getStock().getVersion();
    int displayedQuantity = displayed.getStockQuantity();
    int originalPrice = displayed.getPriceInGrosz();
    boolean originalActive = displayed.isActive();

    // Simulate a reservation after the administrator opened the form.
    displayed.changeStockQuantity(displayedQuantity - 3);

    entityManager.flush();
    entityManager.clear();

    var reserved = variants.findById(id).orElseThrow();

    assertThat(reserved.getStockQuantity()).isEqualTo(7);
    assertThat(reserved.getVersion()).isEqualTo(displayedVersion);
    assertThat(reserved.getStock().getVersion())
      .isEqualTo(displayedStockVersion + 1);

    // The administrator submits an outdated form after receiving 5 items.
    mockMvc.perform(
        patch("/api/admin/products/embroidered-002/variants/{id}", id)
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content("""
            {
              "priceInGrosz": %d,
              "active": %s,
              "stockQuantity": %d,
              "expectedVersion": %d,
              "expectedStockVersion": %d
            }
            """.formatted(
            originalPrice,
            originalActive,
            displayedQuantity + 5,
            displayedVersion,
            displayedStockVersion
          ))
      )
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value(
        "GARMENT_STOCK_VERSION_CONFLICT"
      ));

    entityManager.clear();

    var unchanged = variants.findById(id).orElseThrow();

    assertThat(unchanged.getStockQuantity()).isEqualTo(7);
    assertThat(unchanged.getPriceInGrosz()).isEqualTo(originalPrice);
    assertThat(unchanged.isActive()).isEqualTo(originalActive);
    assertThat(unchanged.getVersion()).isEqualTo(displayedVersion);
  }

  @Test
  void shouldRejectStaleVersionWithoutChangingVariant()
    throws Exception {
    var variant = firstVariant();
    UUID id = variant.getId();
    int originalPrice = variant.getPriceInGrosz();
    boolean originalActive = variant.isActive();
    long originalVersion = variant.getVersion();

    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          id
        )
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(
            18900,
            !originalActive,
            originalVersion + 1
          ))
      )
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value(
        "GARMENT_VARIANT_VERSION_CONFLICT"
      ));

    entityManager.clear();

    var unchanged = variants.findById(id).orElseThrow();

    assertThat(unchanged.getPriceInGrosz()).isEqualTo(originalPrice);
    assertThat(unchanged.isActive()).isEqualTo(originalActive);
    assertThat(unchanged.getVersion()).isEqualTo(originalVersion);
  }

  @Test
  void shouldReturnNotFoundForMissingVariant() throws Exception {
    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          UUID.randomUUID()
        )
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(18900, true, 0))
      )
      .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturnNotFoundForMissingProduct() throws Exception {
    var variant = firstVariant();

    mockMvc.perform(
        patch(
          "/api/admin/products/missing-product/variants/{id}",
          variant.getId()
        )
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(
            18900,
            false,
            variant.getVersion()
          ))
      )
      .andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "{\"priceInGrosz\":0,\"active\":true,\"expectedVersion\":0}",
    "{\"priceInGrosz\":-100,\"active\":true,\"expectedVersion\":0}",
    "{\"active\":true,\"expectedVersion\":0}",
    "{\"priceInGrosz\":18900,\"expectedVersion\":0}",
    "{\"priceInGrosz\":18900,\"active\":true}",
    "{\"priceInGrosz\":18900,\"active\":true,\"expectedVersion\":-1}"
  })
  void shouldRejectInvalidRequestWithoutChangingVariant(String body)
    throws Exception {
    var variant = firstVariant();
    UUID id = variant.getId();
    int originalPrice = variant.getPriceInGrosz();
    boolean originalActive = variant.isActive();
    long originalVersion = variant.getVersion();

    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          id
        )
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(body)
      )
      .andExpect(status().isBadRequest());

    entityManager.clear();

    var unchanged = variants.findById(id).orElseThrow();

    assertThat(unchanged.getPriceInGrosz()).isEqualTo(originalPrice);
    assertThat(unchanged.isActive()).isEqualTo(originalActive);
    assertThat(unchanged.getVersion()).isEqualTo(originalVersion);
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "\"stockQuantity\":5",
    "\"stockQuantity\":0",
    "\"stockQuantity\":5,\"expectedStockVersion\":null",
    "\"stockQuantity\":5,\"expectedStockVersion\":-1",
    "\"compositionPl\":\"Bawełna\",\"compositionEn\":\"Cotton\"",
    "\"compositionPl\":\"Bawełna\",\"compositionEn\":\"Cotton\",\"expectedStockVersion\":-1"
  })
  void shouldRejectInvalidStockVersionWithoutChangingVariantOrStock(
    String stockFields
  ) throws Exception {
    var variant = firstVariant();
    var stock = variant.getStock();

    UUID id = variant.getId();
    int originalPrice = variant.getPriceInGrosz();
    boolean originalActive = variant.isActive();
    long originalVersion = variant.getVersion();
    int originalQuantity = variant.getStockQuantity();
    long originalStockVersion = stock.getVersion();
    String originalCompositionPl = stock.getCompositionPl();
    String originalCompositionEn = stock.getCompositionEn();

    mockMvc.perform(
        patch("/api/admin/products/embroidered-002/variants/{id}", id)
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content("""
          {
            "priceInGrosz": 18900,
            "active": %s,
            "expectedVersion": %d,
            %s
          }
          """.formatted(
            !originalActive,
            originalVersion,
            stockFields
          ))
      )
      .andExpect(status().isBadRequest());

    entityManager.clear();

    var unchanged = variants.findById(id).orElseThrow();
    var unchangedStock = unchanged.getStock();

    assertThat(unchanged.getPriceInGrosz()).isEqualTo(originalPrice);
    assertThat(unchanged.isActive()).isEqualTo(originalActive);
    assertThat(unchanged.getVersion()).isEqualTo(originalVersion);
    assertThat(unchanged.getStockQuantity()).isEqualTo(originalQuantity);
    assertThat(unchangedStock.getVersion()).isEqualTo(originalStockVersion);
    assertThat(unchangedStock.getCompositionPl())
      .isEqualTo(originalCompositionPl);
    assertThat(unchangedStock.getCompositionEn())
      .isEqualTo(originalCompositionEn);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void shouldAllowPriceOrVisibilityUpdateAfterStockReservation(
    boolean changePrice
  ) throws Exception {
    var variant = firstVariant();
    variant.changeStockQuantity(10);

    entityManager.flush();
    entityManager.clear();

    var displayed = variants.findById(variant.getId()).orElseThrow();

    UUID id = displayed.getId();
    long displayedVersion = displayed.getVersion();
    int originalPrice = displayed.getPriceInGrosz();
    boolean originalActive = displayed.isActive();

    int updatedPrice = changePrice
      ? originalPrice + 100
      : originalPrice;

    boolean updatedActive = changePrice
      ? originalActive
      : !originalActive;

    // Simulate a reservation after opening the edit form.
    displayed.changeStockQuantity(7);

    entityManager.flush();
    entityManager.clear();

    var reserved = variants.findById(id).orElseThrow();
    long reservedStockVersion = reserved.getStock().getVersion();

    assertThat(reserved.getVersion()).isEqualTo(displayedVersion);
    assertThat(reserved.getStockQuantity()).isEqualTo(7);

    mockMvc.perform(
        patch("/api/admin/products/embroidered-002/variants/{id}", id)
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(
            updatedPrice,
            updatedActive,
            displayedVersion
          ))
      )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.priceInGrosz").value(updatedPrice))
      .andExpect(jsonPath("$.active").value(updatedActive))
      .andExpect(jsonPath("$.stockQuantity").value(7))
      .andExpect(jsonPath("$.stockVersion").value(
        Math.toIntExact(reservedStockVersion)
      ));

    entityManager.clear();

    var saved = variants.findById(id).orElseThrow();

    assertThat(saved.getPriceInGrosz()).isEqualTo(updatedPrice);
    assertThat(saved.isActive()).isEqualTo(updatedActive);
    assertThat(saved.getVersion()).isEqualTo(displayedVersion + 1);
    assertThat(saved.getStockQuantity()).isEqualTo(7);
    assertThat(saved.getStock().getVersion())
      .isEqualTo(reservedStockVersion);
  }

  @Test
  void shouldShareUpdatedCompositionAcrossVariantsWithoutChangingQuantity()
    throws Exception {

    var sharedVariants = variantsSharingStock();
    var first = sharedVariants.getFirst();
    var second = sharedVariants.getLast();

    UUID firstId = first.getId();
    UUID secondId = second.getId();

    long firstVersion = first.getVersion();
    long secondVersion = second.getVersion();
    long stockVersion = first.getStock().getVersion();
    int originalQuantity = first.getStockQuantity();

    mockMvc.perform(
        patch("/api/admin/products/embroidered-002/variants/{id}", firstId)
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content("""
          {
            "priceInGrosz": %d,
            "active": %s,
            "expectedVersion": %d,
            "expectedStockVersion": %d,
            "compositionPl": "80%% bawełna, 20%% poliester",
            "compositionEn": "80%% cotton, 20%% polyester"
          }
          """.formatted(
            first.getPriceInGrosz(),
            first.isActive(),
            firstVersion,
            stockVersion
          ))
      )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.stockVersion").value(
        Math.toIntExact(stockVersion + 1)
      ))
      .andExpect(jsonPath("$.compositionPl")
        .value("80% bawełna, 20% poliester"))
      .andExpect(jsonPath("$.compositionEn")
        .value("80% cotton, 20% polyester"));

    entityManager.clear();

    var savedFirst = variants.findById(firstId).orElseThrow();
    var savedSecond = variants.findById(secondId).orElseThrow();

    assertThat(savedFirst.getVersion()).isEqualTo(firstVersion);
    assertThat(savedSecond.getVersion()).isEqualTo(secondVersion);

    for (var saved : List.of(savedFirst, savedSecond)) {
      assertThat(saved.getStockQuantity()).isEqualTo(originalQuantity);
      assertThat(saved.getStock().getVersion()).isEqualTo(stockVersion + 1);
      assertThat(saved.getStock().getCompositionPl())
        .isEqualTo("80% bawełna, 20% poliester");
      assertThat(saved.getStock().getCompositionEn())
        .isEqualTo("80% cotton, 20% polyester");
    }
  }

  @Test
  void shouldRejectStaleStockUpdateAfterAnotherVariantChangedSharedStock()
    throws Exception {
    var sharedVariants = variantsSharingStock();
    var first = sharedVariants.getFirst();
    var second = sharedVariants.getLast();

    UUID firstId = first.getId();
    UUID secondId = second.getId();

    long firstVersion = first.getVersion();
    long secondVersion = second.getVersion();
    long displayedStockVersion = second.getStock().getVersion();

    int originalPrice = second.getPriceInGrosz();
    boolean originalActive = second.isActive();
    int originalQuantity = first.getStockQuantity();

    // Another variant updates the shared stock.
    first.changeStockQuantity(originalQuantity + 5);

    entityManager.flush();
    entityManager.clear();

    mockMvc.perform(
        patch("/api/admin/products/embroidered-002/variants/{id}", secondId)
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content("""
          {
            "priceInGrosz": %d,
            "active": %s,
            "stockQuantity": %d,
            "expectedVersion": %d,
            "expectedStockVersion": %d
          }
          """.formatted(
            originalPrice + 100,
            !originalActive,
            originalQuantity + 10,
            secondVersion,
            displayedStockVersion
          ))
      )
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value(
        "GARMENT_STOCK_VERSION_CONFLICT"
      ));

    entityManager.clear();

    var savedFirst = variants.findById(firstId).orElseThrow();
    var savedSecond = variants.findById(secondId).orElseThrow();

    assertThat(savedFirst.getVersion()).isEqualTo(firstVersion);
    assertThat(savedSecond.getVersion()).isEqualTo(secondVersion);
    assertThat(savedSecond.getPriceInGrosz()).isEqualTo(originalPrice);
    assertThat(savedSecond.isActive()).isEqualTo(originalActive);

    for (var saved : List.of(savedFirst, savedSecond)) {
      assertThat(saved.getStockQuantity()).isEqualTo(originalQuantity + 5);
      assertThat(saved.getStock().getVersion())
        .isEqualTo(displayedStockVersion + 1);
    }
  }

  @Test
  void shouldRejectAnonymousUser() throws Exception {
    var variant = firstVariant();

    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          variant.getId()
        )
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(18900, false, variant.getVersion()))
      )
      .andExpect(status().isUnauthorized());
  }

  @Test
  void shouldRejectCustomer() throws Exception {
    var variant = firstVariant();

    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          variant.getId()
        )
          .with(user("customer@example.com").roles("CUSTOMER"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(18900, false, variant.getVersion()))
      )
      .andExpect(status().isForbidden());
  }

  @Test
  void shouldRejectRequestWithoutCsrf() throws Exception {
    var variant = firstVariant();

    mockMvc.perform(
        patch(
          "/api/admin/products/embroidered-002/variants/{id}",
          variant.getId()
        )
          .with(verifiedAdmin("admin@example.com"))
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(18900, false, variant.getVersion()))
      )
      .andExpect(status().isForbidden());
  }

  @Test
  void shouldRejectVariantBelongingToAnotherProduct()
    throws Exception {
    entityManager.createNativeQuery("""
      INSERT INTO products (
        id,
        slug,
        product_type,
        active,
        made_to_order,
        personalization_available
      )
      SELECT
        'test-other-sweatshirt',
        'test-other-sweatshirt',
        product_type,
        active,
        made_to_order,
        personalization_available
      FROM products
      WHERE id = 'embroidered-002'
      """).executeUpdate();

    var variant = firstVariant();
    UUID id = variant.getId();
    int originalPrice = variant.getPriceInGrosz();
    boolean originalActive = variant.isActive();
    long originalVersion = variant.getVersion();

    mockMvc.perform(
        patch(
          "/api/admin/products/test-other-sweatshirt/variants/{id}",
          id
        )
          .with(verifiedAdmin("admin@example.com"))
          .with(csrf())
          .contentType(MediaType.APPLICATION_JSON)
          .content(requestBody(
            18900,
            !originalActive,
            originalVersion
          ))
      )
      .andExpect(status().isNotFound());

    entityManager.clear();

    var unchanged = variants.findById(id).orElseThrow();

    assertThat(unchanged.getProductId()).isEqualTo("embroidered-002");
    assertThat(unchanged.getPriceInGrosz()).isEqualTo(originalPrice);
    assertThat(unchanged.isActive()).isEqualTo(originalActive);
    assertThat(unchanged.getVersion()).isEqualTo(originalVersion);
  }

  private List<GarmentVariant> variantsSharingStock() {
    var sharedVariants = entityManager.createQuery("""
      SELECT v
      FROM GarmentVariant v
      WHERE v.productId = :productId
        AND v.archived = false
        AND EXISTS (
          SELECT other.id
          FROM GarmentVariant other
          WHERE other.stock = v.stock
            AND other.id <> v.id
            AND other.archived = false
        )
      ORDER BY v.stock.id, v.id
      """, GarmentVariant.class)
      .setParameter("productId", "embroidered-002")
      .setMaxResults(2)
      .getResultList();

    assertThat(sharedVariants).hasSize(2);

    var first = sharedVariants.getFirst();
    var second = sharedVariants.getLast();

    assertThat(first.getId()).isNotEqualTo(second.getId());
    assertThat(first.getStock().getId())
      .isEqualTo(second.getStock().getId());

    return sharedVariants;
  }

  private GarmentVariant firstVariant() {
    return variants.findAllByProductId(
      "embroidered-002",
      PageRequest.of(0, 1)
    ).getContent().getFirst();
  }

  private String requestBody(
    int priceInGrosz,
    boolean active,
    long expectedVersion
  ) {
    return """
      {
        "priceInGrosz": %d,
        "active": %s,
        "expectedVersion": %d
      }
      """.formatted(priceInGrosz, active, expectedVersion);
  }
}
