package uk.gov.defra.trade.imports.testsupport;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class JsonText {

  private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

  private JsonText() {}

  public static JsonNode parse(String text) {
    return JSON_MAPPER.readTree(text);
  }

  public static JsonNode parse(byte[] bytes) {
    return JSON_MAPPER.readTree(bytes);
  }
}
