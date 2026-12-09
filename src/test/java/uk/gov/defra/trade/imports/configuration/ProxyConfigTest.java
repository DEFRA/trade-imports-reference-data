package uk.gov.defra.trade.imports.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class ProxyConfigTest {

    private final ProxyConfig proxyConfig = new ProxyConfig();

    @AfterEach
    void clearProxyProperties() {
        System.clearProperty("http.proxyHost");
        System.clearProperty("http.proxyPort");
        System.clearProperty("https.proxyHost");
        System.clearProperty("https.proxyPort");
    }

    @Test
    void configureProxy_unparseableUrl_setsNoProxyAndLogsTheRedactedUrlWithoutThrowable() {
        String proxyUrl = "http://proxy-user:s3cret-password@proxy example:3128";
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", proxyUrl);

        var events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

        assertThat(System.getProperty("http.proxyHost")).isNull();
        assertThat(events).hasSize(1);
        assertThat(keyValues(events.getFirst()).get("tenant.message").toString())
            .contains("***@")
            .doesNotContain("proxy-user")
            .doesNotContain("password");
        assertThat(events.getFirst().getThrowableProxy()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "proxy-user:s3cret-password@proxy.example:3128",
        "http://proxy-user:s3cret@password@proxy.example:3128"
    })
    void configureProxy_unusableUrlWithCredentials_setsNoProxyAndLogsTheUrlRedactedWithoutThrowable(String proxyUrl) {
        ReflectionTestUtils.setField(proxyConfig, "httpProxy", proxyUrl);

        var events = loggedBy(ProxyConfig.class, proxyConfig::configureProxy);

        assertThat(System.getProperty("http.proxyHost")).isNull();
        assertThat(events).isNotEmpty().allSatisfy(event -> {
            assertThat(keyValues(event).get("tenant.message").toString())
                .contains("***@")
                .doesNotContain("proxy-user")
                .doesNotContain("password");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void redactCredentials_replacesUserInfoAndKeepsSchemeHostAndPort() {
        assertThat(ProxyConfig.redactCredentials("http://user:secret@proxy.example:3128"))
            .isEqualTo("http://***@proxy.example:3128");
    }

    @Test
    void redactCredentials_leavesUrlWithoutCredentialsUnchanged() {
        assertThat(ProxyConfig.redactCredentials("http://proxy.example:3128"))
            .isEqualTo("http://proxy.example:3128");
    }
}
