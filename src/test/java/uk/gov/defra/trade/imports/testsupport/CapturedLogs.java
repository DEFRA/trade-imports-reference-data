package uk.gov.defra.trade.imports.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;

public final class CapturedLogs {

  private CapturedLogs() {}

  @FunctionalInterface
  public interface ThrowingRunnable {
    void run() throws Exception;
  }

  /**
   * Runs the action and returns every event the owner's logger wrote meanwhile, from any thread,
   * with the MDC as it was when each event was logged.
   */
  public static List<ILoggingEvent> loggedBy(Class<?> loggerOwner, ThrowingRunnable action) {
    Logger logger = (Logger) LoggerFactory.getLogger(loggerOwner);
    List<ILoggingEvent> events = new CopyOnWriteArrayList<>();
    AppenderBase<ILoggingEvent> appender =
        new AppenderBase<>() {
          @Override
          protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            events.add(event);
          }
        };
    appender.start();
    logger.addAppender(appender);
    try {
      action.run();
    } catch (RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException(e);
    } finally {
      logger.detachAppender(appender);
      appender.stop();
    }
    return events;
  }

  public static ILoggingEvent assertOneLine(
      List<ILoggingEvent> lines, Level level, String formattedMessage) {
    assertThat(lines).hasSize(1);
    ILoggingEvent line = lines.getFirst();
    assertThat(line.getLevel()).isEqualTo(level);
    assertThat(line.getFormattedMessage()).isEqualTo(formattedMessage);
    return line;
  }

  public record LoggedLine(String message, String tenantMessage) {}

  public static List<LoggedLine> loggedLinesOf(List<ILoggingEvent> lines) {
    return lines.stream()
        .map(
            line -> {
              Object tenantMessage = keyValues(line).get("tenant.message");
              return new LoggedLine(
                  line.getFormattedMessage(),
                  tenantMessage == null ? null : tenantMessage.toString());
            })
        .toList();
  }

  public static void assertThrowable(ILoggingEvent line, String className, String message) {
    assertThat(line.getThrowableProxy()).isNotNull();
    assertThat(line.getThrowableProxy().getClassName()).isEqualTo(className);
    assertThat(line.getThrowableProxy().getMessage()).isEqualTo(message);
  }

  public static Map<String, Object> keyValues(ILoggingEvent event) {
    Map<String, Object> keyValues = new LinkedHashMap<>();
    List<KeyValuePair> pairs = event.getKeyValuePairs();
    if (pairs != null) {
      pairs.forEach(pair -> keyValues.put(pair.key, pair.value));
    }
    return keyValues;
  }
}
