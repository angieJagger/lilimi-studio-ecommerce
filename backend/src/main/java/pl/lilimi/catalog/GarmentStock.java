package pl.lilimi.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.util.UUID;

@Entity
@Table(name = "garment_stock")
public class GarmentStock {

  @Id
  private UUID id;

  @Version
  @Column(name = "version", nullable = false)
  private long version;

  @Column(nullable = false)
  private int quantity;

  @Column(name = "composition_pl", length = 300)
  private String compositionPl;

  @Column(name = "composition_en", length = 300)
  private String compositionEn;

  protected GarmentStock() {
    // Required by JPA.
  }

  public UUID getId() {
    return id;
  }

  public long getVersion() {
    return version;
  }

  public int getAvailableQuantity() {
    return Math.max(0, quantity);
  }

  public String getCompositionPl() {
    return compositionPl;
  }

  public String getCompositionEn() {
    return compositionEn;
  }

  public void changeComposition(String polish, String english) {
    String normalizedPolish = normalizeComposition(polish);
    String normalizedEnglish = normalizeComposition(english);

    this.compositionPl = normalizedPolish;
    this.compositionEn = normalizedEnglish;
  }

  public void setAvailableQuantity(int quantity) {
    if (quantity < 0) {
      throw new IllegalArgumentException("Stock quantity cannot be negative");
    }

    this.quantity = quantity;
  }

  public void release(int quantity) {
    this.quantity = Math.addExact(this.quantity, quantity);
  }

  private static String normalizeComposition(String value) {
    if (value == null) {
      throw new IllegalArgumentException("Composition is required");
    }

    String normalized = value.strip();

    if (normalized.isEmpty() || normalized.length() > 300) {
      throw new IllegalArgumentException(
        "Composition must contain between 1 and 300 characters"
      );
    }

    return normalized;
  }
}
