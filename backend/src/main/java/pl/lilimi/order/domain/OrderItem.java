package pl.lilimi.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "order_items")
public class OrderItem {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "order_id", nullable = false, updatable = false)
  private Order order;

  @Column(name = "position", nullable = false)
  private int position;

  @Column(name = "kind", length = 32, nullable = false)
  private String kind;

  @Column(name = "product_id", length = 64, nullable = false)
  private String productId;

  @Column(name = "digital_package_id", updatable = false)
  private UUID digitalPackageId;

  @Column(name = "product_name", length = 200, nullable = false)
  private String productName;

  @Column(name = "pattern_id", length = 64)
  private String patternId;

  @Column(name = "pattern_name", length = 200)
  private String patternName;

  @Column(name = "fit", length = 16)
  private String fit;

  @Column(name = "size", length = 8)
  private String size;

  @Column(name = "color", length = 16)
  private String color;

  @Column(name = "embroidery_option_id", length = 32)
  private String embroideryOptionId;

  @Column(name = "physical_options", columnDefinition = "text")
  private String physicalOptions;

  @Column(name = "stock_reserved", nullable = false)
  private boolean stockReserved;

  @Column(name = "reserved_variant_id")
  private UUID reservedVariantId;

  @Column(name = "quantity", nullable = false)
  private int quantity;

  @Column(name = "unit_price_in_grosz", nullable = false)
  private long unitPriceInGrosz;

  @Column(name = "line_total_in_grosz", nullable = false)
  private long lineTotalInGrosz;

  @Column(name = "vat_rate", updatable = false)
  private Integer vatRate;
  @Column(name = "net_total_in_grosz", updatable = false)
  private Long netTotalInGrosz;
  @Column(name = "vat_total_in_grosz", updatable = false)
  private Long vatTotalInGrosz;

  public Integer getVatRate() { return vatRate; }
  public Long getNetTotalInGrosz() { return netTotalInGrosz; }
  public Long getVatTotalInGrosz() { return vatTotalInGrosz; }

  public void snapshotVat(int rate) {
    if (id != null || vatRate != null) throw new IllegalStateException("Tax snapshot is immutable");
    var tax = VatAmounts.of(lineTotalInGrosz, rate);
    vatRate = rate;
    netTotalInGrosz = tax.net();
    vatTotalInGrosz = tax.vat();
  }

  protected OrderItem() {
    // Required by JPA.
  }

  private OrderItem(
    Order order,
    int position,
    String kind,
    String productId,
    String productName,
    int quantity,
    long unitPriceInGrosz
  ) {
    if (order == null || position < 1) {
      throw new IllegalArgumentException("Invalid order item reference");
    }

    if (quantity < 1 || unitPriceInGrosz <= 0) {
      throw new IllegalArgumentException("Invalid order item amounts");
    }

    this.order = order;
    this.position = position;
    this.kind = kind;
    this.productId = productId;
    this.productName = productName;
    this.quantity = quantity;
    this.unitPriceInGrosz = unitPriceInGrosz;
    this.lineTotalInGrosz = Math.multiplyExact(
      unitPriceInGrosz,
      quantity
    );
  }

  public static OrderItem digital(
    Order order,
    int position,
    String productId,
    String productName,
    UUID digitalPackageId,
    long unitPriceInGrosz
  ) {
    if (digitalPackageId == null) {
      throw new IllegalArgumentException(
        "Digital order item requires a package"
      );
    }

    var item = new OrderItem(
      order,
      position,
      "digital",
      productId,
      productName,
      1,
      unitPriceInGrosz
    );

    item.digitalPackageId = digitalPackageId;

    return item;
  }

  public static OrderItem sweatshirt(
    Order order,
    int position,
    String productId,
    String productName,
    String patternId,
    String patternName,
    String fit,
    String size,
    String color,
    String embroideryOptionId,
    int quantity,
    long unitPriceInGrosz
  ) {
    var item = new OrderItem(
      order,
      position,
      "sweatshirt",
      productId,
      productName,
      quantity,
      unitPriceInGrosz
    );

    item.patternId = patternId;
    item.patternName = patternName;
    item.fit = fit;
    item.size = size;
    item.color = color;
    item.embroideryOptionId = embroideryOptionId;

    return item;
  }

  public static OrderItem physical(
    Order order, int position, String productId, String productName,
    Map<String, String> options, int quantity, long unitPriceInGrosz
  ) {
    var item = new OrderItem(order, position, "physical", productId, productName, quantity, unitPriceInGrosz);
    if (!options.isEmpty()) {
      item.physicalOptions = options.entrySet().stream()
        .sorted(Map.Entry.comparingByKey())
        .map(option -> option.getKey() + ": " + option.getValue())
        .collect(Collectors.joining(" · "));
    }
    return item;
  }

  public void markStockReserved() {
    stockReserved = true;
  }

  public void markVariantStockReserved(UUID variantId) {
    reservedVariantId = variantId;
    markStockReserved();
  }

  public UUID getReservedVariantId() {
    return reservedVariantId;
  }

  public void markStockReleased() {
    stockReserved = false;
  }

  public boolean isStockReserved() {
    return stockReserved;
  }

  public String getPhysicalOptions() {
    return physicalOptions;
  }

  public UUID getId() {
    return id;
  }

  public Order getOrder() {
    return order;
  }

  public int getPosition() {
    return position;
  }

  public String getKind() {
    return kind;
  }

  public String getProductId() {
    return productId;
  }

  public UUID getDigitalPackageId() {
    return digitalPackageId;
  }

  public String getProductName() {
    return productName;
  }

  public String getPatternId() {
    return patternId;
  }

  public String getPatternName() {
    return patternName;
  }

  public String getFit() {
    return fit;
  }

  public String getSize() {
    return size;
  }

  public String getColor() {
    return color;
  }

  public String getEmbroideryOptionId() {
    return embroideryOptionId;
  }

  public int getQuantity() {
    return quantity;
  }

  public long getUnitPriceInGrosz() {
    return unitPriceInGrosz;
  }

  public long getLineTotalInGrosz() {
    return lineTotalInGrosz;
  }
}
