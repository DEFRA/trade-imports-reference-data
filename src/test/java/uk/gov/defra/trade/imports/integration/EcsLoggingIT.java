package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.testsupport.CapturedConsole.captureSystemOutWhileLoggerAt;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import uk.gov.defra.trade.imports.testsupport.CapturedConsole;
import uk.gov.defra.trade.imports.testsupport.FailingHealthCheckConfig;

@AutoConfigureMockMvc
class EcsLoggingIT extends IntegrationBase {

    private static final String WEB_LOGGER = "org.springframework.web";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void requestLogging_shouldWriteTheRequestFieldsNestedAndNotFlat() throws Exception {
        CapturedConsole console = captureSystemOutWhileLoggerAt(
                WEB_LOGGER,
                Level.DEBUG,
                () -> mockMvc.perform(get("/actuator/info").header("x-cdp-request-id", "test-trace-123"))
                        .andExpect(status().isNotFound()));

        JsonNode logJson = console.firstJsonLine(EcsLoggingIT::isRequestLine);

        assertThat(logJson.has("@timestamp")).isTrue();
        assertThat(logJson.has("log.level")).isTrue();
        assertThat(logJson.has("message")).isTrue();
        assertThat(logJson.path("trace").path("id").asString()).isEqualTo("test-trace-123");
        assertThat(logJson.path("http").path("request").path("method").asString()).isEqualTo("GET");
        assertThat(logJson.path("url").path("path").asString()).isEqualTo("/actuator/info");
        assertThat(logJson.path("log").path("logger").asString()).isNotBlank();
        assertThat(logJson.path("process").path("thread").path("name").asString()).isNotBlank();
        assertThat(logJson.has("service.name")).isTrue();
        assertThat(logJson.has("service.version")).isTrue();
        assertThat(logJson.has("trace.id")).isFalse();
        assertThat(logJson.has("http.request.method")).isFalse();
        assertThat(logJson.has("url.path")).isFalse();
    }

    @Test
    void healthEndpoint_shouldBeFilteredFromLogs() throws Exception {
        CapturedConsole console = captureSystemOutWhileLoggerAt(
                WEB_LOGGER,
                Level.DEBUG,
                () -> mockMvc.perform(get("/health")).andExpect(status().isOk()));

        assertThat(console.text()).doesNotContain("/health");
    }

    @Test
    void missingTraceIdHeader_shouldOmitTraceId() throws Exception {
        CapturedConsole console = captureSystemOutWhileLoggerAt(
                WEB_LOGGER,
                Level.DEBUG,
                () -> mockMvc.perform(get("/actuator/info")).andExpect(status().isNotFound()));

        assertThat(console.jsonLines())
                .filteredOn(EcsLoggingIT::isRequestLine)
                .isNotEmpty()
                .noneMatch(line -> line.has("trace") || line.has("trace.id"));
    }

    @Nested
    @Import(FailingHealthCheckConfig.class)
    class WithAFailingHealthCheck {

        @Autowired
        private MockMvc mockMvcWithFailingHealthCheck;

        @Test
        void healthEndpoint_shouldWriteOnlyTheHealthCheckWarning_whenAHealthCheckFails()
                throws Exception {
            CapturedConsole console = captureSystemOutWhileLoggerAt(WEB_LOGGER, Level.DEBUG, () -> {
                mockMvcWithFailingHealthCheck.perform(get("/health"))
                        .andExpect(status().isServiceUnavailable());
                mockMvcWithFailingHealthCheck.perform(get("/actuator/info"))
                        .andExpect(status().isNotFound());
            });

            assertThat(console.jsonLines())
                    .extracting(line -> line.path("url").path("path").asString())
                    .contains("/actuator/info");
            assertThat(console.jsonLines())
                    .filteredOn(line -> line.path("url").path("path").asString().equals("/health"))
                    .extracting(
                            line -> line.path("log.level").asString(),
                            line -> line.path("message").asString())
                    .containsExactly(tuple("WARN", "Health check failed"));
        }
    }

    private static boolean isRequestLine(JsonNode line) {
        return line.path("url").has("path");
    }
}
