package uk.gov.defra.trade.imports.integration;

import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.mockserver.client.MockServerClient;
import org.mockserver.model.HttpRequest;
import org.mockserver.model.JsonBody;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.mockserver.MockServerContainer;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.lifecycle.Startables;
import uk.gov.defra.trade.imports.testsupport.ContainerImages;

@Slf4j
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("integration-test")
@AutoConfigureTestRestTemplate
abstract class IntegrationBase {

  static final List<String> SERVICES_TO_MOCK = List.of("mdm-service");
  static final String SEARCH_PATH = "/mdm-service/mdm/trade/product/search";

  private MockServerClient mockServerClient;

  static final MockServerContainer MOCK_SERVER_CONTAINER =
      new MockServerContainer(ContainerImages.mockServerOfClientRelease());

  static MongoDBContainer MONGO_CONTAINER = new MongoDBContainer(
      ContainerImages.named("mongo")).withReplicaSet().withExposedPorts(27017);

  static {
    Startables.deepStart(
        MONGO_CONTAINER, MOCK_SERVER_CONTAINER
    ).join();
  }

  @DynamicPropertySource
  static void setProperties(DynamicPropertyRegistry registry) {
    registerMockedServiceUrls(registry);
    registry.add("spring.data.mongodb.uri", MONGO_CONTAINER::getReplicaSetUrl);
    registry.add("spring.data.mongodb.ssl.enabled", () -> "false");
  }

  private static void registerMockedServiceUrls(DynamicPropertyRegistry registry) {
    SERVICES_TO_MOCK.forEach(
        service -> registry.add("%s.url".formatted(service),
            () -> "%s/%s/".formatted(MOCK_SERVER_CONTAINER.getEndpoint(), service)));
    registry.add("trade-auth.api.url",
        () -> MOCK_SERVER_CONTAINER.getEndpoint() + "/trade-auth/token");
  }

  MockServerClient usingStub() {
    if (mockServerClient == null) {
      mockServerClient = new MockServerClient(MOCK_SERVER_CONTAINER.getHost(),
          MOCK_SERVER_CONTAINER.getServerPort());
      log.info(
          "You should be able to find the dashboard here : http://{}:{}/mockserver/dashboard",
          MOCK_SERVER_CONTAINER.getHost(), MOCK_SERVER_CONTAINER.getServerPort());
    }
    return mockServerClient;
  }

  protected void stubMdmPortsResponse() {
    stubTradeAuthToken();
    stubMdmGet("/mdm-service/mdm/trade/bcp/poes", "integration/mdm-poe-response.json");
  }

  protected void stubMdmCountriesResponse() {
    stubTradeAuthToken();
    stubMdmGet("/mdm-service/mdm/geo/countries", "integration/mdm-countries-response.json");
  }

  protected void stubTradeAuthToken() {
    usingStub()
        .when(request().withMethod("POST").withPath("/trade-auth/token"))
        .respond(response()
            .withStatusCode(200)
            .withContentType(org.mockserver.model.MediaType.APPLICATION_JSON)
            .withBody("{\"access_token\":\"test-token\",\"expires_on\":9999999999999}"));
  }

  protected void stubMdmGet(String path, String fixture) {
    stubMdmGet(request().withPath(path), fixture);
  }

  protected void stubMdmGet(HttpRequest mdmRequest, String fixture) {
    usingStub()
        .when(mdmRequest.withMethod("GET"))
        .respond(response()
            .withStatusCode(200)
            .withHeader("x-ms-middleware-request-id", "test-trace-id")
            .withContentType(org.mockserver.model.MediaType.APPLICATION_JSON)
            .withBody(getJsonFromFile(fixture)));
  }

  protected HttpRequest searchRequest(String term) {
    return request().withMethod("GET").withPath(SEARCH_PATH).withQueryStringParameter("q", term);
  }

  protected void stubSearchAnswering(String term, int status) {
    usingStub().when(searchRequest(term)).respond(response().withStatusCode(status));
  }

  @SneakyThrows
  JsonBody getJsonFromFile(String filename) {
    return new JsonBody(
        Files.readString(Paths.get(getClass().getClassLoader().getResource(filename).toURI())));
  }

  @AfterEach
  void tearDown() {
    usingStub().reset();
  }
}
