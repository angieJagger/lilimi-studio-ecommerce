package pl.lilimi.shop;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ShopConfigurationController {
  private final boolean demo;

  public ShopConfigurationController(
    @Value("${lilimi.shop.demo:true}") boolean demo
  ) {
    this.demo = demo;
  }

  @GetMapping("/api/shop/configuration")
  public ResponseEntity<ShopConfiguration> configuration() {
    return ResponseEntity.ok()
      .cacheControl(CacheControl.noStore())
      .body(new ShopConfiguration(demo));
  }

  public record ShopConfiguration(boolean demo) {
  }
}
