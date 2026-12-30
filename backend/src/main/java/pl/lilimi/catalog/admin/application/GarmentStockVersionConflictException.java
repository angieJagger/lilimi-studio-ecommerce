package pl.lilimi.catalog.admin.application;

public final class GarmentStockVersionConflictException
  extends RuntimeException {

  public GarmentStockVersionConflictException() {
    super("Shared stock was modified. Reload variants before updating.");
  }
}
