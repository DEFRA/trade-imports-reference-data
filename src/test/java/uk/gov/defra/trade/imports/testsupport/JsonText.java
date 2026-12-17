package uk.gov.defra.trade.imports.testsupport;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class JsonText {

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  private JsonText() {}

  public static JsonNode parse(String text) {
    try {
      return OBJECT_MAPPER.readTree(text);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
