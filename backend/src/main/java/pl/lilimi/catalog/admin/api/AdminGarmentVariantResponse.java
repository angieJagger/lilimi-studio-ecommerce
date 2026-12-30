package pl.lilimi.catalog.admin.api;

import pl.lilimi.catalog.GarmentVariant;

import java.util.UUID;

public record AdminGarmentVariantResponse(
  UUID id,
  long version,
  long stockVersion,
  String productId,
  String patternId,
  String embroideryOptionId,
  String fit,
  String size,
  String color,
  int priceInGrosz,
  String currency,
  int stockQuantity,
  boolean active,
  String compositionPl,
  String compositionEn
) {

  public static AdminGarmentVariantResponse from(
    GarmentVariant variant
  ) {
    return new AdminGarmentVariantResponse(
      variant.getId(),
      variant.getVersion(),
      variant.getStock().getVersion(),
      variant.getProductId(),
      variant.getPatternId(),
      variant.getEmbroideryOptionId(),
      variant.getFit(),
      variant.getSize(),
      variant.getColor(),
      variant.getPriceInGrosz(),
      "PLN",
      variant.getStockQuantity(),
      variant.isActive(),
      variant.getStock().getCompositionPl(),
      variant.getStock().getCompositionEn()
    );
  }
}
