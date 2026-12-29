package pl.lilimi.catalog;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.json.JsonMapper;

@Converter
public class ProductDetailsConverter implements AttributeConverter<ProductDetails, String> {
  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  public String convertToDatabaseColumn(ProductDetails value) {
    return value == null ? null : MAPPER.writeValueAsString(value);
  }
  public ProductDetails convertToEntityAttribute(String value) {
    return value == null ? null : MAPPER.readValue(value, ProductDetails.class);
  }
}
