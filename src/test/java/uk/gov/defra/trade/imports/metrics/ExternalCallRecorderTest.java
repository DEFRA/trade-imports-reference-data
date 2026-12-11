package uk.gov.defra.trade.imports.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.metrics.ExternalCall.MDM_GET_COUNTRIES;
import static uk.gov.defra.trade.imports.metrics.ExternalCall.TRADE_TOKEN;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.assertOneLineWithFields;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.testsupport.ExternalCallMeters.recordedCalls;
import static uk.gov.defra.trade.imports.testsupport.ExternalCallMeters.totalDurationMillis;
import static uk.gov.defra.trade.imports.testsupport.ExternalCallMeters.failureValuesRecorded;
import static uk.gov.defra.trade.imports.testsupport.ExternalCallMeters.failedCalls;
import static uk.gov.defra.trade.imports.testsupport.ExternalCallMeters.timedFailureLineFields;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExternalCallRecorderTest {

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final ExternalCallRecorder recorder = new ExternalCallRecorder(meterRegistry);

  @Test
  void recordSuccess_shouldRecordTheDurationAndAZeroFailure() {
    recorder.recordSuccess(MDM_GET_COUNTRIES, Duration.ofMillis(7));

    assertThat(recordedCalls(meterRegistry, "mdm", "get-countries")).isEqualTo(1);
    assertThat(totalDurationMillis(meterRegistry, "mdm", "get-countries")).isEqualTo(7);
    assertThat(failureValuesRecorded(meterRegistry, "mdm", "get-countries")).isEqualTo(1);
    assertThat(failedCalls(meterRegistry, "mdm", "get-countries")).isZero();
  }

  @Test
  void recordFailure_shouldRecordTheDurationAndAFailureOfOne() {
    recorder.recordFailure(TRADE_TOKEN, Duration.ofMillis(3), new IOException("connection refused"));

    assertThat(recordedCalls(meterRegistry, "trade-token", "client-credentials-token"))
        .isEqualTo(1);
    assertThat(totalDurationMillis(meterRegistry, "trade-token", "client-credentials-token"))
        .isEqualTo(3);
    assertThat(failureValuesRecorded(meterRegistry, "trade-token", "client-credentials-token"))
        .isEqualTo(1);
    assertThat(failedCalls(meterRegistry, "trade-token", "client-credentials-token"))
        .isEqualTo(1);
  }

  @Test
  void recordSuccess_shouldLogOneInfoLineWithTheEventFieldsAndANanosecondDuration() {
    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () -> recorder.recordSuccess(MDM_GET_COUNTRIES, Duration.ofMillis(2)));

    assertThat(lines).hasSize(1);
    ILoggingEvent line = lines.getFirst();
    assertThat(line.getLevel()).isEqualTo(Level.INFO);
    assertThat(line.getFormattedMessage())
        .isEqualTo("External call succeeded");
    assertThat(keyValues(line))
        .containsEntry("event.category", "external-call")
        .containsEntry("event.action", "mdm/get-countries")
        .containsEntry("event.outcome", "success")
        .containsEntry("event.duration", 2_000_000L);
    assertThat(line.getThrowableProxy()).isNull();
  }

  @Test
  void recordFailure_shouldLogOneWarnLineWithTheCausesClassAndMessageAndNoStackTrace() {
    IOException cause = new IOException("connection refused");

    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () -> recorder.recordFailure(MDM_GET_COUNTRIES, Duration.ofMillis(4), cause));

    assertOneLineWithFields(
        lines,
        Level.WARN,
        "External call failed",
        timedFailureLineFields("mdm/get-countries", Duration.ofMillis(4), cause));
  }

  @Test
  void recordFailure_shouldLeaveOutTheErrorMessage_whenTheCauseHasNone() {
    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () ->
                recorder.recordFailure(
                    MDM_GET_COUNTRIES, Duration.ofMillis(4), new IllegalStateException()));

    assertOneLineWithFields(
        lines,
        Level.WARN,
        "External call failed",
        Map.of(
            "event.category", "external-call",
            "event.action", "mdm/get-countries",
            "event.outcome", "failure",
            "event.duration", 4_000_000L,
            "error.type", "java.lang.IllegalStateException"));
  }

  @Test
  void recordFailure_shouldLogOneWarnLineWithTheStatusCode_whenTheDependencyAnsweredWithAnError() {
    List<ILoggingEvent> lines =
        loggedBy(
            ExternalCallRecorder.class,
            () -> recorder.recordFailure(MDM_GET_COUNTRIES, Duration.ofMillis(5), 503));

    assertThat(lines).hasSize(1);
    ILoggingEvent line = lines.getFirst();
    assertThat(line.getLevel()).isEqualTo(Level.WARN);
    assertThat(line.getFormattedMessage())
        .isEqualTo("External call failed");
    assertThat(keyValues(line))
        .containsEntry("event.outcome", "failure")
        .containsEntry("http.response.status_code", 503)
        .doesNotContainKeys("error.type", "error.message");
    assertThat(line.getThrowableProxy()).isNull();
    assertThat(failedCalls(meterRegistry, "mdm", "get-countries")).isEqualTo(1);
  }
}
