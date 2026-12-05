package uk.gov.defra.trade.imports.configuration;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import uk.gov.defra.trade.imports.logging.LogFields;
import uk.gov.defra.trade.imports.logging.NamedValuesText;

@Configuration
@Slf4j
public class ProxyConfig {

    @Value("${cdp.proxyUrl}")
    private String httpProxy;

    @PostConstruct
    public void configureProxy() {

        if (httpProxy == null || httpProxy.isEmpty()) {
            log.info("No HTTP_PROXY configured - using direct connections");
            return;
        }

        try {
            URI proxyUri = URI.create(httpProxy);
            String proxyHost = proxyUri.getHost();
            int proxyPort = proxyUri.getPort();

            if (proxyHost == null || proxyPort == -1) {
                log.atWarn()
                    .addKeyValue(
                        LogFields.TENANT_MESSAGE,
                        NamedValuesText.of(
                            "proxy", redactCredentials(httpProxy), "expected", "http://host:port"))
                    .log("Invalid HTTP_PROXY format");
                return;
            }

            setProxySystemProperties(proxyHost, proxyPort);
            ProxySelector.setDefault(ProxySelector.of(new InetSocketAddress(proxyHost, proxyPort)));

            log.atInfo()
                .addKeyValue(
                    LogFields.TENANT_MESSAGE,
                    NamedValuesText.of("host", proxyHost, "port", proxyPort))
                .log("HTTP proxy configured");

        } catch (IllegalArgumentException e) {
            log.atError()
                .addKeyValue(
                    LogFields.TENANT_MESSAGE,
                    NamedValuesText.of("proxy", redactCredentials(httpProxy)))
                .setCause(e)
                .log("Failed to parse HTTP_PROXY");
        }
    }

    static String redactCredentials(String proxyUrl) {
        return proxyUrl.replaceFirst("(?s)^([^/@]*//)?.*@", "$1***@");
    }

    private static void setProxySystemProperties(String proxyHost, int proxyPort) {
        System.setProperty("http.proxyHost", proxyHost);
        System.setProperty("http.proxyPort", String.valueOf(proxyPort));
        System.setProperty("https.proxyHost", proxyHost);
        System.setProperty("https.proxyPort", String.valueOf(proxyPort));
    }
}
