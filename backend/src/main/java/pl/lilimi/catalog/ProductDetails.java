package pl.lilimi.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ProductDetails(
    @NotNull @Size(max = 20) List<@NotNull @Valid Entry> entries
) {
  public ProductDetails { entries = entries == null ? List.of() : List.copyOf(entries); }

  public record Entry(
      @NotNull @Pattern(regexp = "fileFormats|fileSizes|designDimensions|compatibility|license|composition|care|manufacturer|responsiblePerson|productIdentifier|safety|measurements") String key,
      @NotNull @Size(max = 2000) String pl,
      @NotNull @Size(max = 2000) String en
  ) {}
}
