package io.paymos;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import java.util.ArrayList;
import java.util.List;

final class JsonSupport {
  static final ObjectMapper MAPPER =
      new ObjectMapper()
          .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
          .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL)
          .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
          .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, true);

  private JsonSupport() {}

  static String optionalText(JsonNode node, String fieldName) {
    JsonNode value = node.path(fieldName);
    return value.isTextual() ? value.asText() : null;
  }

  static List<String> stringList(JsonNode node, String fieldName) {
    JsonNode values = node.path(fieldName);
    if (!values.isArray()) return List.of();
    List<String> result = new ArrayList<>();
    for (JsonNode value : values) {
      if (value.isTextual()) result.add(value.asText());
    }
    return List.copyOf(result);
  }
}
