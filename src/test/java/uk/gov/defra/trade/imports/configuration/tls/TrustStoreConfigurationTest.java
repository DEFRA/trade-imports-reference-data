package uk.gov.defra.trade.imports.configuration.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedLinesOf;
import static uk.gov.defra.trade.imports.testsupport.TestCertificates.validCertificateLoader;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.gov.defra.trade.imports.testsupport.CapturedLogs.LoggedLine;

class TrustStoreConfigurationTest {

    @Test
    void customSslContext_shouldLogZeroCustomCertificates_whenNoCertProvided() {
        TrustStoreConfiguration config = new TrustStoreConfiguration(new CertificateLoader(null));

        List<ILoggingEvent> lines =
            loggedBy(TrustStoreConfiguration.class, config::customSslContext);

        assertThat(loggedLinesOf(lines)).containsExactly(
            new LoggedLine(Level.INFO, "Initializing custom SSL context with CDP certificates", Map.of()),
            new LoggedLine(
                Level.INFO, "No custom certificates found, using default JVM trust store only", Map.of()),
            new LoggedLine(
                Level.INFO,
                "Custom SSL context initialized",
                Map.of("tenant.message", "customCertificates 0")));
    }

    @Test
    void customSslContext_shouldLogCertificateAliasAndOneCustomCertificate_whenCertIsProvided() {
        TrustStoreConfiguration config = new TrustStoreConfiguration(validCertificateLoader());

        List<ILoggingEvent> lines =
            loggedBy(TrustStoreConfiguration.class, Level.DEBUG, config::customSslContext);

        assertThat(loggedLinesOf(lines)).containsSubsequence(
            new LoggedLine(
                Level.DEBUG,
                "Added certificate to custom trust store",
                Map.of("tenant.message", "certificateAlias TRUSTSTORE_CDP_ROOT_CA")),
            new LoggedLine(
                Level.INFO,
                "Custom SSL context initialized",
                Map.of("tenant.message", "customCertificates 1")));
    }
}
