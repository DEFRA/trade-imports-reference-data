package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.mockserver.client.MockServerClient;
import org.mockserver.model.MediaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.mockserver.MockServerContainer;
import uk.gov.defra.trade.imports.client.MdmClient;
import uk.gov.defra.trade.imports.client.MdmCountry;
import uk.gov.defra.trade.imports.testsupport.ContainerImages;

@SpringBootTest
@ActiveProfiles("integration-test")
@DirtiesContext
class MdmThroughCdpProxyIT {

    private static final String MDM_HOST = "mdm.example";
    private static final int MDM_PORT = 1080;
    private static final int SQUID_PORT = 3128;

    private static final SSLSocketFactory JVM_HTTPS_SOCKET_FACTORY =
        HttpsURLConnection.getDefaultSSLSocketFactory();

    private static final Network NETWORK = Network.newNetwork();

    @SuppressWarnings("resource")
    private static final MockServerContainer MDM = new MockServerContainer(
        ContainerImages.mockServerMatchingClient())
        .withEnv("MOCKSERVER_SSL_SUBJECT_ALTERNATIVE_NAME_DOMAINS", MDM_HOST)
        .withNetwork(NETWORK)
        .withNetworkAliases(MDM_HOST);

    @SuppressWarnings("resource")
    private static final GenericContainer<?> SQUID = new GenericContainer<>(
        ContainerImages.named("squid"))
        .withNetwork(NETWORK)
        .withExposedPorts(SQUID_PORT)
        .withCopyToContainer(Transferable.of("""
            http_port 3128
            http_access allow all
            cache deny all
            access_log stdio:/var/log/squid/access.log
            read_timeout 2 seconds
            """), "/etc/squid/squid.conf")
        .waitingFor(Wait.forLogMessage(".*Accepting HTTP Socket connections.*", 1));

    static {
        trustOnlyTheMockServerCertificateAuthority();
        Startables.deepStart(MDM, SQUID).join();
        stubMdm();
    }

    @DynamicPropertySource
    static void registerCdpMdmPath(DynamicPropertyRegistry registry) {
        String mdmBaseUrl = "https://%s:%d".formatted(MDM_HOST, MDM_PORT);
        registry.add("mdm-service.url", () -> mdmBaseUrl + "/mdm-service/");
        registry.add("trade-auth.api.url", () -> mdmBaseUrl + "/trade-auth/token");
        registry.add("HTTP_PROXY",
            () -> "http://%s:%d".formatted(SQUID.getHost(), SQUID.getMappedPort(SQUID_PORT)));
        registry.add("spring.data.mongodb.uri", IntegrationBase.MONGO_CONTAINER::getReplicaSetUrl);
    }

    @AfterAll
    static void restoreJvmHttpsSocketFactory() {
        HttpsURLConnection.setDefaultSSLSocketFactory(JVM_HTTPS_SOCKET_FACTORY);
    }

    @Autowired
    private MdmClient mdmClient;

    @Test
    void startup_withHttpProxySet_leavesTheJvmWideProxySettingsUnset() {
        assertThat(List.of("http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort"))
            .allSatisfy(property -> assertThat(System.getProperty(property)).as(property).isNull());
        assertThat(ProxySelector.getDefault().select(URI.create("https://" + MDM_HOST)))
            .containsExactly(Proxy.NO_PROXY);
    }

    @Test
    void getCountries_returnsTheCountries_whenTheTokenEndpointAndMdmAreReachedOverHttpsThroughTheProxy()
        throws Exception {
        long tunnelsBefore = tunnelsToMdm();

        ResponseEntity<List<MdmCountry>> response = mdmClient.getCountries("test", null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotEmpty();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
            assertThat(tunnelsToMdm()).isGreaterThan(tunnelsBefore));
    }

    private static long tunnelsToMdm() throws IOException, InterruptedException {
        return SQUID.execInContainer("cat", "/var/log/squid/access.log").getStdout().lines()
            .filter(line -> line.contains("TCP_TUNNEL/200")
                && line.contains("CONNECT " + MDM_HOST + ":" + MDM_PORT))
            .count();
    }

    private static void stubMdm() {
        MockServerClient mdm = new MockServerClient(MDM.getHost(), MDM.getServerPort());
        mdm.when(request().withMethod("POST").withPath("/trade-auth/token"))
            .respond(response()
                .withStatusCode(200)
                .withContentType(MediaType.APPLICATION_JSON)
                .withBody("{\"access_token\":\"test-token\",\"expires_on\":9999999999999}"));
        mdm.when(request().withMethod("GET").withPath("/mdm-service/mdm/geo/countries"))
            .respond(response()
                .withStatusCode(200)
                .withContentType(MediaType.APPLICATION_JSON)
                .withBody(fixture("integration/mdm-countries-response.json")));
    }

    private static String fixture(String resource) {
        try (InputStream in = MdmThroughCdpProxyIT.class.getClassLoader().getResourceAsStream(resource)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void trustOnlyTheMockServerCertificateAuthority() {
        try (InputStream caPem = MockServerClient.class.getResourceAsStream(
            "/org/mockserver/socket/CertificateAuthorityCertificate.pem")) {
            KeyStore trustStore = KeyStore.getInstance("PKCS12");
            trustStore.load(null, null);
            trustStore.setCertificateEntry("mockserver-ca",
                CertificateFactory.getInstance("X.509").generateCertificate(caPem));
            TrustManagerFactory trustManagers =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagers.init(trustStore);
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagers.getTrustManagers(), null);
            HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.getSocketFactory());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
