package pl.lilimi.catalog.admin.api;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateGarmentVariantRequest(
  @NotNull
  @Positive
  Integer priceInGrosz,

  @NotNull
  Boolean active,

  @PositiveOrZero
  Integer stockQuantity,

  @NotNull
  @PositiveOrZero
  Long expectedVersion,

  @PositiveOrZero
  Long expectedStockVersion,

  @Size(max = 300)
  String compositionPl,

  @Size(max = 300)
  String compositionEn
) {

  @AssertTrue(
    message = "Stock version is required when updating quantity or composition"
  )
  public boolean isStockVersionValid() {
    boolean updatesStock = stockQuantity != null
      || compositionPl != null
      || compositionEn != null;

    return !updatesStock || expectedStockVersion != null;
  }

  @AssertTrue(
    message = "Provide non-blank composition in both languages or omit both"
  )
  public boolean isCompositionValid() {
    if (compositionPl == null && compositionEn == null) {
      return true;
    }

    return compositionPl != null
      && compositionEn != null
      && !compositionPl.isBlank()
      && !compositionEn.isBlank();
  }
}
