package pl.lilimi.shop;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PublicSitePropertiesTest {

  @ParameterizedTest
  @CsvSource({
    "https://store.example.com/, https://store.example.com",
    "https://store.example.com:8443, https://store.example.com:8443",
    "http://localhost:4200/, http://localhost:4200",
    "http://127.0.0.1:8088, http://127.0.0.1:8088"
  })
  void shouldNormalizePublicBaseUrl(String address, String expected) {
    assertThat(new PublicSiteProperties(address).publicBaseUrl()).isEqualTo(expected);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {
    " ",
    "http://store.example.com",
    "https://user@store.example.com",
    "https://store.example.com?redirect=other",
    "https://store.example.com#fragment",
    "https://store.example.com/unexpected",
    "https://store.example.com:65536",
    "http://localhost:0",
    "/relative"
  })
  void shouldRejectInvalidPublicBaseUrl(String address) {
    assertThatIllegalArgumentException()
      .isThrownBy(() -> new PublicSiteProperties(address));
  }
}
