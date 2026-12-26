package pl.lilimi.shop;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ShopConfigurationControllerTest {
  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void shouldExposeConfiguredModeWithoutCaching(boolean demo) {
    var properties = new ShopProperties(
      "Test Shop",
      "contact@example.com",
      demo
    );

    var response = new ShopConfigurationController(properties)
      .configuration();

    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().demo()).isEqualTo(demo);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
  }


}
