package pl.lilimi.catalog.admin.api;

import jakarta.validation.Valid;
import pl.lilimi.catalog.PhysicalDraftConfiguration.ShippingPackage;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Positive;
import java.util.List;

public record SaveProductRequest(
  @NotNull @PositiveOrZero Long expectedVersion,
  @NotNull @Valid UpdateProductTranslationRequest pl,
  @NotNull @Valid UpdateProductTranslationRequest en,
  @Positive Integer digitalPriceInGrosz,
  @Positive Integer physicalPriceInGrosz,
  @PositiveOrZero Integer stockQuantity,
  @Valid ShippingPackage shippingPackage,
  @NotNull @Size(max = 10) List<@NotNull @Valid SaveProductImageRequest> images,
  Boolean madeToOrder,
  Boolean personalizationAvailable,
  @Valid pl.lilimi.catalog.ProductDetails details,
  @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(100) Integer vatRate,
  @Positive Integer maxOrderQuantity,
  Boolean resetOrderQuantityLimit
) {
  public SaveProductRequest(Long expectedVersion, UpdateProductTranslationRequest pl,
      UpdateProductTranslationRequest en, Integer digitalPriceInGrosz,
      Integer physicalPriceInGrosz, Integer stockQuantity, ShippingPackage shippingPackage,
      List<SaveProductImageRequest> images) {
    this(expectedVersion, pl, en, digitalPriceInGrosz, physicalPriceInGrosz,
      stockQuantity, shippingPackage, images, null, null, null, null, null, null);
  }

  public SaveProductRequest(Long expectedVersion, UpdateProductTranslationRequest pl,
      UpdateProductTranslationRequest en, Integer digitalPriceInGrosz,
      Integer physicalPriceInGrosz, Integer stockQuantity, ShippingPackage shippingPackage,
      List<SaveProductImageRequest> images, Boolean madeToOrder, Boolean personalizationAvailable) {
    this(expectedVersion, pl, en, digitalPriceInGrosz, physicalPriceInGrosz,
      stockQuantity, shippingPackage, images, madeToOrder, personalizationAvailable,
      null, null, null, null);
  }
}
