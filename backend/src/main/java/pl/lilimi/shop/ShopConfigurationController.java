package pl.lilimi.shop;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ShopConfigurationController {
  private final ShopProperties shopProperties;

  public ShopConfigurationController(ShopProperties shopProperties) {
    this.shopProperties = shopProperties;
  }

  @GetMapping("/api/shop/configuration")
  public ResponseEntity<ShopConfiguration> configuration() {
    return ResponseEntity.ok()
      .cacheControl(CacheControl.noStore())
      .body(new ShopConfiguration(shopProperties.demo()));
  }

  public record ShopConfiguration(boolean demo) {
  }
}
