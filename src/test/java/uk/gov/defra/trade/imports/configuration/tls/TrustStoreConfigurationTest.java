package uk.gov.defra.trade.imports.configuration.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedLinesOf;
import static uk.gov.defra.trade.imports.testsupport.TestCertificates.validCertificateLoader;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.gov.defra.trade.imports.testsupport.CapturedLogs.LoggedLine;

class TrustStoreConfigurationTest {

    @Test
    void customSslContext_shouldLogZeroCustomCertificates_whenNoCertProvided() {
        TrustStoreConfiguration config = new TrustStoreConfiguration(new CertificateLoader(null));

        List<ILoggingEvent> lines =
            loggedBy(TrustStoreConfiguration.class, config::customSslContext);

        assertThat(loggedLinesOf(lines)).containsExactly(
            new LoggedLine("Initializing custom SSL context with CDP certificates", null),
            new LoggedLine("No custom certificates found, using default JVM trust store only", null),
            new LoggedLine("Custom SSL context initialized", "customCertificates 0"));
    }

    @Test
    void customSslContext_shouldLogCertificateAliasAndOneCustomCertificate_whenCertIsProvided() {
        TrustStoreConfiguration config = new TrustStoreConfiguration(validCertificateLoader());

        List<ILoggingEvent> lines =
            loggedBy(TrustStoreConfiguration.class, Level.DEBUG, config::customSslContext);

        assertThat(loggedLinesOf(lines)).containsSubsequence(
            new LoggedLine("Added certificate to custom trust store", "certificateAlias TRUSTSTORE_CDP_ROOT_CA"),
            new LoggedLine("Custom SSL context initialized", "customCertificates 1"));
    }
}
