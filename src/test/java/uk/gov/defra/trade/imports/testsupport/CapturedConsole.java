package uk.gov.defra.trade.imports.testsupport;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

public final class CapturedConsole implements AutoCloseable {

  private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
  private final PrintStream originalOut = System.out;

  private CapturedConsole() {
    System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
  }

  public static CapturedConsole captureSystemOut() {
    return new CapturedConsole();
  }

  public static CapturedConsole captureSystemOutWhileLoggerAt(
      String loggerName, Level level, CapturedLogs.ThrowingRunnable action) throws Exception {
    CapturedConsole console = captureSystemOut();
    try (console) {
      CapturedLogs.runWithLoggerAt(loggerName, level, action);
    }
    return console;
  }

  public String text() {
    return captured.toString(StandardCharsets.UTF_8);
  }

  public List<JsonNode> jsonLines() {
    return Arrays.stream(text().split("\n"))
        .map(String::trim)
        .filter(line -> line.startsWith("{"))
        .map(EmfDocuments::parse)
        .toList();
  }

  public JsonNode firstJsonLine(Predicate<JsonNode> matches) {
    List<JsonNode> lines = jsonLines();
    return lines.stream()
        .filter(matches)
        .findFirst()
        .orElseThrow(
            () ->
                new AssertionError(
                    "None of the " + lines.size() + " captured console JSON lines matches"));
  }

  @Override
  public void close() {
    System.setOut(originalOut);
  }
}
