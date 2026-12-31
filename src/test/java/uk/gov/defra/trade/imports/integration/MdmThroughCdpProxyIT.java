package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import uk.gov.defra.trade.imports.client.MdmClient;
import uk.gov.defra.trade.imports.exceptions.TokenEndpointUnavailableException;
import uk.gov.defra.trade.imports.testsupport.ContainerImages;

@SpringBootTest
@ActiveProfiles("integration-test")
@DirtiesContext
class MdmThroughCdpProxyIT {

    private static final String UNREACHABLE_MDM_HOST = "mdm.invalid";
    private static final int SQUID_PORT = 3128;
    private static final String ACCESS_LOG = "/var/log/squid/access.log";

    @SuppressWarnings("resource")
    private static final GenericContainer<?> SQUID = new GenericContainer<>(
        ContainerImages.named("squid"))
        .withExposedPorts(SQUID_PORT)
        .withCopyToContainer(Transferable.of("""
            http_port %d
            http_access allow all
            cache deny all
            access_log stdio:%s
            """.formatted(SQUID_PORT, ACCESS_LOG)), "/etc/squid/squid.conf")
        .waitingFor(Wait.forListeningPort());

    static {
        SQUID.start();
    }

    @DynamicPropertySource
    static void registerCdpMdmPath(DynamicPropertyRegistry registry) {
        String mdmBaseUrl = "https://" + UNREACHABLE_MDM_HOST;
        registry.add("mdm-service.url", () -> mdmBaseUrl + "/mdm-service/");
        registry.add("trade-auth.api.url", () -> mdmBaseUrl + "/trade-auth/token");
        registry.add("HTTP_PROXY",
            () -> "http://%s:%d".formatted(SQUID.getHost(), SQUID.getMappedPort(SQUID_PORT)));
        registry.add("spring.data.mongodb.uri", IntegrationBase.MONGO_CONTAINER::getReplicaSetUrl);
    }

    @Autowired
    private MdmClient mdmClient;

    @Test
    void startup_withHttpProxySet_leavesTheJvmWideProxySettingsUnset() {
        assertThat(List.of("http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort"))
            .allSatisfy(property -> assertThat(System.getProperty(property)).as(property).isNull());
        assertThat(ProxySelector.getDefault().select(URI.create("https://" + UNREACHABLE_MDM_HOST)))
            .containsExactly(Proxy.NO_PROXY);
    }

    @Test
    void getCountries_opensAConnectTunnelToMdmThroughTheProxy() {
        assertThatThrownBy(() -> mdmClient.getCountries("test", null, null))
            .isInstanceOf(TokenEndpointUnavailableException.class);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
            assertThat(squidAccessLog())
                .anyMatch(line -> line.contains("CONNECT " + UNREACHABLE_MDM_HOST + ":443")));
    }

    private static List<String> squidAccessLog() throws IOException, InterruptedException {
        return SQUID.execInContainer("cat", ACCESS_LOG).getStdout().lines().toList();
    }
}
