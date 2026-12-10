package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.testsupport.CapturedConsole.captureSystemOut;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import uk.gov.defra.trade.imports.testsupport.CapturedConsole;
import uk.gov.defra.trade.imports.testsupport.FailingHealthCheckConfig;

@AutoConfigureMockMvc
class EcsLoggingIT extends IntegrationBase {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void requestLogging_shouldWriteTheRequestFieldsNestedAndNotFlat() throws Exception {
        CapturedConsole console = consoleWhileWebLoggerAtDebug(
                () -> mockMvc.perform(get("/actuator/info").header("x-cdp-request-id", "test-trace-123"))
                        .andExpect(status().isNotFound()));

        JsonNode logJson = requestLogLine(console);

        assertThat(logJson.has("@timestamp")).isTrue();
        assertThat(logJson.has("log.level")).isTrue();
        assertThat(logJson.has("message")).isTrue();
        assertThat(logJson.path("trace").path("id").asText()).isEqualTo("test-trace-123");
        assertThat(logJson.path("http").path("request").path("method").asText()).isEqualTo("GET");
        assertThat(logJson.path("url").path("path").asText()).isEqualTo("/actuator/info");
        assertThat(logJson.path("log").path("logger").asText()).isNotBlank();
        assertThat(logJson.path("process").path("thread").path("name").asText()).isNotBlank();
        assertThat(logJson.has("service.name")).isTrue();
        assertThat(logJson.has("service.version")).isTrue();
        assertThat(logJson.has("trace.id")).isFalse();
        assertThat(logJson.has("http.request.method")).isFalse();
        assertThat(logJson.has("url.path")).isFalse();
        assertThat(logJson.has("url.full")).isFalse();
    }

    @Test
    void healthEndpoint_shouldBeFilteredFromLogs() throws Exception {
        CapturedConsole console = consoleWhileWebLoggerAtDebug(
                () -> mockMvc.perform(get("/health")).andExpect(status().isOk()));

        assertThat(console.text()).doesNotContain("/health");
    }

    @Test
    void missingTraceIdHeader_shouldOmitTraceId() throws Exception {
        CapturedConsole console = consoleWhileWebLoggerAtDebug(
                () -> mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound()));

        assertThat(requestLogLine(console).has("trace")).isFalse();
    }

    @Nested
    @Import(FailingHealthCheckConfig.class)
    class WithAFailingHealthCheck {

        @Autowired
        private MockMvc mockMvcWithFailingHealthCheck;

        @Test
        void healthEndpoint_shouldWriteOnlyTheHealthCheckWarning_whenAHealthCheckFails()
                throws Exception {
            CapturedConsole console = consoleWhileWebLoggerAtDebug(() -> {
                mockMvcWithFailingHealthCheck.perform(get("/health"))
                        .andExpect(status().isServiceUnavailable());
                mockMvcWithFailingHealthCheck.perform(get("/actuator/info"))
                        .andExpect(status().isNotFound());
            });

            assertThat(console.jsonLines())
                    .extracting(line -> line.path("url").path("path").asText())
                    .contains("/actuator/info");
            assertThat(console.jsonLines())
                    .filteredOn(line -> line.path("url").path("path").asText().equals("/health"))
                    .extracting(
                            line -> line.path("log.level").asText(),
                            line -> line.path("message").asText())
                    .containsExactly(tuple("WARN", "Health check failed"));
        }
    }

    private static CapturedConsole consoleWhileWebLoggerAtDebug(Requests requests) throws Exception {
        Logger webLogger = (Logger) LoggerFactory.getLogger("org.springframework.web");
        Level configuredLevel = webLogger.getLevel();
        webLogger.setLevel(Level.DEBUG);
        CapturedConsole console = captureSystemOut();
        try (console) {
            requests.perform();
        } finally {
            webLogger.setLevel(configuredLevel);
        }
        return console;
    }

    private static JsonNode requestLogLine(CapturedConsole console) {
        return console.jsonLines().stream()
                .filter(line -> line.path("url").has("path"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No console line has url.path"));
    }

    @FunctionalInterface
    private interface Requests {
        void perform() throws Exception;
    }
}
