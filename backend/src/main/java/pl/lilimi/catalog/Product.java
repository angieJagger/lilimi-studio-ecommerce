package pl.lilimi.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {

  @Id
  @Column(name = "id", length = 64, nullable = false)
  private String id;

  @Version
  @Column(name = "version", nullable = false)
  private long version;

  @Column(name = "translations_revision", nullable = false)
  private long translationsRevision;

  @Column(name = "price_revision", nullable = false)
  private long priceRevision;

  @Column(name = "images_revision", nullable = false)
  private long imagesRevision;

  @Column(name = "slug", length = 160, nullable = false, unique = true)
  private String slug;

  @Column(name = "product_code", length = 64)
  private String productCode;

  @Convert(converter = ProductTypeConverter.class)
  @Column(name = "product_type", length = 32, nullable = false)
  private ProductType productType;

  @Convert(converter = PhysicalDraftConfigurationConverter.class)
  @Column(name = "physical_configuration", columnDefinition = "text")
  private PhysicalDraftConfiguration physicalConfiguration;

  @Convert(converter = ProductDetailsConverter.class)
  @Column(name = "details", columnDefinition = "text")
  private ProductDetails details;

  @Column(name = "vat_rate", nullable = false)
  private int vatRate = 23;

  public int getVatRate() { return vatRate; }

  public void changeVatRate(Integer rate) {
    if (rate == null) return;
    if (rate < 0 || rate > 100) throw new IllegalArgumentException("Invalid VAT rate");
    vatRate = rate;
  }

  public ProductDetails getDetails() { return details; }

  public void changeDetails(ProductDetails value) {
    if (value == null) return;
    var allowed = productType == ProductType.DIGITAL
        ? java.util.Set.of("fileFormats", "fileSizes", "designDimensions", "compatibility", "license")
        : java.util.Set.of("composition", "care", "manufacturer", "responsiblePerson", "productIdentifier", "safety", "measurements");
    var seen = new java.util.HashSet<String>();
    for (var entry : value.entries()) {
      if (!allowed.contains(entry.key()) || !seen.add(entry.key())) {
        throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.BAD_REQUEST, "Invalid or repeated product detail");
      }
    }
    details = value;
  }

  @Column(name = "stock_quantity")
  private Integer stockQuantity;

  @Column(name = "max_order_quantity")
  private Integer maxOrderQuantity;

  @Column(name = "active", nullable = false)
  private boolean active;

  @Column(name = "archived", nullable = false)
  private boolean archived;

  @Column(name = "made_to_order", nullable = false)
  private boolean madeToOrder;

  @Column(name = "personalization_available", nullable = false)
  private boolean personalizationAvailable;

  @Column(
    name = "created_at",
    nullable = false,
    insertable = false,
    updatable = false
  )
  private Instant createdAt;

  protected Product() {
    // Required by JPA.
  }

  public static Product createDraft(
    String slug,
    String productCode,
    ProductType productType
  ) {
    var product = new Product();
    product.id = UUID.randomUUID().toString();
    product.slug = slug;
    product.productCode = productCode;
    product.productType = productType;
    product.active = false;
    return product;
  }

  public void changePhysicalConfiguration(PhysicalDraftConfiguration configuration) {
    if (productType != ProductType.PHYSICAL) {
      throw new IllegalStateException("Only physical products have a physical configuration");
    }
    physicalConfiguration = configuration;
  }

  public PhysicalDraftConfiguration getPhysicalConfiguration() {
    return physicalConfiguration;
  }

  public Integer getStockQuantity() {
    return stockQuantity;
  }

  public void changeStockQuantity(int quantity) {
    if (productType != ProductType.PHYSICAL || quantity < 0) {
      throw new IllegalArgumentException("Invalid physical product stock quantity");
    }

    stockQuantity = quantity;
  }

  public Integer getMaxOrderQuantity() {
    return maxOrderQuantity;
  }

  public void changeMaxOrderQuantity(Integer quantity) {
    if (quantity != null) {
      if (productType == ProductType.DIGITAL) {
        throw new IllegalStateException(
          "Digital products cannot have an individual order quantity limit"
        );
      }

      if (quantity < 1) {
        throw new IllegalArgumentException(
          "Order quantity limit must be positive"
        );
      }
    }

    maxOrderQuantity = quantity;
  }

  public boolean isArchived() {
    return archived;
  }

  public void archive() {
    active = false;
    archived = true;
  }

  public void changeVisibility(boolean active) {
    this.active = active;
  }

  public void markTranslationsChanged() {
    translationsRevision = Math.addExact(
      translationsRevision,
      1
    );
  }

  public void markPriceChanged() {
    priceRevision = Math.addExact(priceRevision, 1);
  }

  public void markImagesChanged() {
    imagesRevision = Math.addExact(imagesRevision, 1);
  }

  public String getId() {
    return id;
  }

  public long getVersion() {
    return version;
  }

  public String getSlug() {
    return slug;
  }

  public String getProductCode() {
    return productCode;
  }

  public ProductType getProductType() {
    return productType;
  }

  public boolean isActive() {
    return active;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public boolean isMadeToOrder() {
    return madeToOrder;
  }

  public void changeFulfilmentOptions(Boolean madeToOrder, Boolean personalizationAvailable) {
    if (madeToOrder != null) this.madeToOrder = madeToOrder;
    if (personalizationAvailable != null) this.personalizationAvailable = personalizationAvailable;
  }

  public boolean isPersonalizationAvailable() {
    return personalizationAvailable;
  }
}
