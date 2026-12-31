package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockserver.model.HttpError;
import org.mockserver.model.HttpRequest;
import org.mockserver.verify.VerificationTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import uk.gov.defra.trade.imports.client.MdmClient;
import uk.gov.defra.trade.imports.client.TradeApiClient;
import uk.gov.defra.trade.imports.commodities.CommodityGroup;
import uk.gov.defra.trade.imports.commodities.CommodityLine;
import uk.gov.defra.trade.imports.commodities.CommoditySearchResponse;
import uk.gov.defra.trade.imports.commodities.CommoditySpecies;
import uk.gov.defra.trade.imports.commodities.SpeciesCheckRequest;
import uk.gov.defra.trade.imports.commodities.SpeciesCheckResponse;

class CommoditiesControllerIT extends IntegrationBase {

  private static final String SEARCH_PATH = "/mdm-service/mdm/trade/product/search";
  private static final String SPECIES_OF_0102_PATH =
      "/mdm-service/mdm/trade/product/commodities/0102/species";
  private static final String COMMODITIES_PATH = "/mdm-service/mdm/trade/product/commodities";

  @Autowired
  private TestRestTemplate restTemplate;

  @BeforeEach
  void stubServices() {
    stubTradeAuthToken();
    stubSearch("dog", "integration/mdm-product-search-dog-response.json");
    stubSearch("0102", "integration/mdm-product-search-0102-response.json");
    stubSearch("cattle", "integration/mdm-product-search-cattle-response.json");
    stubMdmGet(SPECIES_OF_0102_PATH, "integration/mdm-product-species-0102-response.json");
    stubMdmGet(COMMODITIES_PATH, "integration/mdm-commodities-response.json");
  }

  @Test
  void searchCommodities_leavesOutTheCodesMdmFlagsAsGerminal() {
    ResponseEntity<CommoditySearchResponse> response =
        restTemplate.getForEntity("/commodities?q=cattle", CommoditySearchResponse.class);

    assertThat(response.getBody().groups()).containsExactly(CommodityGroup.builder()
        .code("0102")
        .species(List.of(species("Bos taurus", "Cattle or Cow")))
        .build());
    usingStub().verify(
        request().withMethod("GET").withPath(COMMODITIES_PATH)
            .withQueryStringParameter("codes", "0102,05111000")
            .withQueryStringParameter("dataset", "gbnag"),
        VerificationTimes.exactly(1));
  }

  @Test
  void searchGerminalCommodities_listsOnlyTheCodesMdmFlagsAsGerminal() {
    ResponseEntity<CommoditySearchResponse> response = restTemplate.getForEntity(
        "/commodities/germinal?q=cattle", CommoditySearchResponse.class);

    assertThat(response.getBody().groups()).containsExactly(CommodityGroup.builder()
        .code("05111000")
        .species(List.of(species("Bos taurus", "Cattle or Cow")))
        .build());
  }

  @Test
  void searchCommodities_groupsMdmSpeciesRowsUnderTheirCodes() {
    stubSearch("bison", "integration/mdm-product-search-bison-response.json");

    ResponseEntity<CommoditySearchResponse> response =
        restTemplate.getForEntity("/commodities?q=bison", CommoditySearchResponse.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody().total()).isEqualTo(3);
    assertThat(response.getBody().groups()).containsExactly(
        CommodityGroup.builder()
            .code("0102")
            .species(List.of(
                species("Bison bison", "Bisons Spp"),
                species("Bison bonasus", "European Bison")))
            .build(),
        CommodityGroup.builder()
            .code("01061900")
            .species(List.of(species("Bison bonasus", "European Bison")))
            .build());
  }

  @Test
  void searchCommodities_leavesOutAnMdmRowOfAnUnknownResultType() {
    stubSearch("bovine", "integration/mdm-product-search-unknown-result-type-response.json");

    ResponseEntity<CommoditySearchResponse> response =
        restTemplate.getForEntity("/commodities?q=bovine", CommoditySearchResponse.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody().total()).isEqualTo(1);
    assertThat(response.getBody().groups()).containsExactly(CommodityGroup.builder()
        .code("0102")
        .species(List.of(species("Bos taurus", "Cattle or Cow")))
        .build());
  }

  @Test
  void searchCommodities_listsAndCountsTheSpeciesOfACommodityFoundByCode() {
    ResponseEntity<CommoditySearchResponse> response =
        restTemplate.getForEntity("/commodities?q=0102", CommoditySearchResponse.class);

    assertThat(response.getBody().total()).isEqualTo(15);
    assertThat(response.getBody().groups()).containsExactly(CommodityGroup.builder()
        .code("0102")
        .species(List.of(
            species("Bos", "Cattle"),
            species("Bubalus", "water buffalos"),
            species("Poephagus spp.", "Animals"),
            species("Bison bonasus", "European Bison"),
            species("Bos taurus", "Cattle or Cow"),
            species("Bibos spp.", "Cattle"),
            species("Novibos spp.", "Cattle"),
            species("Bos sp.", "Cattle"),
            species("Bubalus bubalis", "Water Buffalo"),
            species("Elephas maximus", "Asian Elephant"),
            species("Loxodonta africana", "African elephant"),
            species("Bison", "Bison"),
            species("Bison bison", "Bisons Spp"),
            species("Ovibos", "Muskoxen"),
            species("Syncerus", "African Buffaloes")))
        .build());
  }

  @Test
  void searchCommodities_asksMdmForThePageAndSizeGiven() {
    ResponseEntity<CommoditySearchResponse> response = restTemplate.getForEntity(
        "/commodities?q=dog&page=1&size=10", CommoditySearchResponse.class);

    assertThat(response.getBody().page()).isEqualTo(1);
    assertThat(response.getBody().size()).isEqualTo(10);
    usingStub().verify(
        request().withMethod("GET").withPath(SEARCH_PATH)
            .withQueryStringParameter("q", "dog")
            .withQueryStringParameter("page", "1")
            .withQueryStringParameter("size", "10"),
        VerificationTimes.exactly(1));
  }

  @Test
  void searchCommodities_asksMdmForOneHundredResults_whenNoSizeIsGiven() {
    restTemplate.getForEntity("/commodities?q=dog", String.class);

    usingStub().verify(
        request().withMethod("GET").withPath(SEARCH_PATH)
            .withQueryStringParameter("q", "dog")
            .withQueryStringParameter("dataset", "gbnag")
            .withQueryStringParameter("page", "0")
            .withQueryStringParameter("size", "100"),
        VerificationTimes.exactly(1));
  }

  @Test
  void checkSpecies_returnsTheLinesMdmDoesNotListUnderTheirCode() {
    SpeciesCheckRequest request = SpeciesCheckRequest.builder().lines(List.of(
        CommodityLine.builder().code("0102").latinName("Bos taurus").build(),
        CommodityLine.builder().code("0102").latinName("Bos spp.").build())).build();

    ResponseEntity<SpeciesCheckResponse> response = restTemplate.postForEntity(
        "/commodities/species-check", request, SpeciesCheckResponse.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody().unlisted())
        .containsExactly(CommodityLine.builder().code("0102").latinName("Bos spp.").build());
    usingStub().verify(
        request().withMethod("GET").withPath(SPECIES_OF_0102_PATH)
            .withQueryStringParameter("dataset", "gbnag")
            .withQueryStringParameter("page", "0")
            .withQueryStringParameter("size", "100"),
        VerificationTimes.exactly(1));
  }

  @Test
  void openApiDocument_describesEachCommodityEndpointAndTheirFields() {
    JsonNode document = restTemplate.getForObject("/v3/api-docs", JsonNode.class);

    JsonNode schemas = document.path("components").path("schemas");
    assertThat(document.at("/paths/~1commodities/get/summary").asText())
        .isEqualTo("Search species by name or commodity code");
    assertThat(document.at("/paths/~1commodities~1germinal/get/summary").asText())
        .isEqualTo("Search germinal product species by name or commodity code");
    assertThat(document.at("/paths/~1commodities~1species-check/post/summary").asText())
        .isEqualTo("Check chosen species are still listed under their codes");
    assertThat(schemas.at("/CommoditySpecies/required"))
        .extracting(JsonNode::asText).containsExactly("latinName");
    assertThat(schemas.at("/CommoditySpecies/properties/commonName/type"))
        .extracting(JsonNode::asText).containsExactly("string", "null");
    assertThat(schemas.at("/SpeciesCheckRequest/required"))
        .extracting(JsonNode::asText).containsExactly("lines");
    assertThat(schemas.at("/SpeciesCheckResponse/properties/unlisted/description").asText())
        .isEqualTo("Lines whose species MDM does not list under their code");
    assertThat(schemas.at("/CommoditySearchResponse/required"))
        .extracting(JsonNode::asText)
        .containsExactlyInAnyOrder("total", "page", "size", "groups");
  }

  @Test
  void checkSpecies_answersServiceUnavailable_whenMdmSendsNoBody() {
    usingStub()
        .when(request().withMethod("GET")
            .withPath("/mdm-service/mdm/trade/product/commodities/0103/species"))
        .respond(response().withStatusCode(200));
    SpeciesCheckRequest request = SpeciesCheckRequest.builder().lines(List.of(
        CommodityLine.builder().code("0103").latinName("Sus scrofa").build())).build();

    ResponseEntity<String> response = restTemplate.postForEntity(
        "/commodities/species-check", request, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/commodities", "/commodities/germinal"})
  void searchCommodities_doesNotCallMdm_forAOneCharacterTermOnEitherSearch(String path) {
    ResponseEntity<String> response = restTemplate.getForEntity(path + "?q=d", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).isEqualTo("{\"total\":0,\"page\":0,\"size\":100,\"groups\":[]}");
    usingStub().verify(request().withPath(SEARCH_PATH), VerificationTimes.never());
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "/commodities?q=dog&page=-1", "/commodities?q=dog&size=0", "/commodities?q=dog&size=101",
      "/commodities?q=dog&page=first", "/commodities?q=dog&size=many",
      "/commodities/germinal?q=dog&page=-1", "/commodities/germinal?q=dog&size=0",
      "/commodities/germinal?q=dog&size=101", "/commodities/germinal?q=dog&page=first",
      "/commodities/germinal?q=dog&size=many"})
  void searchCommodities_answersBadRequestWithoutCallingMdm_forPagingOutsideItsLimits(
      String url) {
    ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    usingStub().verify(request().withPath(SEARCH_PATH), VerificationTimes.never());
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "",
      "{",
      "{}",
      "{\"lines\":null}",
      "{\"lines\":[null]}",
      "{\"lines\":[{\"latinName\":\"Bos taurus\"}]}",
      "{\"lines\":[{\"code\":\"0102\",\"latinName\":\" \"}]}"})
  void checkSpecies_answersBadRequestWithoutCallingMdm_forABodyThatIsNotAListOfLines(
      String body) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);

    ResponseEntity<String> response = restTemplate.postForEntity(
        "/commodities/species-check", new HttpEntity<>(body, headers), String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    usingStub().verify(request().withPath(SPECIES_OF_0102_PATH), VerificationTimes.never());
  }

  @ParameterizedTest
  @ValueSource(ints = {502, 503, 504})
  void searchCommodities_answersServiceUnavailable_whenMdmIsDown(int mdmStatus) {
    stubSearchAnswering("fox", mdmStatus);

    ResponseEntity<String> response =
        restTemplate.getForEntity("/commodities?q=fox", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
  }

  @Test
  void searchCommodities_answersServiceUnavailable_whenMdmDropsTheConnection() {
    usingStub().when(searchRequest("fox")).error(HttpError.error().withDropConnection(true));

    ResponseEntity<String> response =
        restTemplate.getForEntity("/commodities?q=fox", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 401, 500})
  void searchCommodities_answersInternalServerError_forAnMdmStatusOtherThanUnavailable(int mdmStatus) {
    stubSearchAnswering("fox", mdmStatus);

    ResponseEntity<String> response =
        restTemplate.getForEntity("/commodities?q=fox", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
  }

  @Test
  void searchCommodities_logsNothingFromTheTokenOrMdmClients_withTheirLoggersAtDebug() {
    List<ILoggingEvent> tokenClientEvents = loggedBy(TradeApiClient.class, Level.DEBUG, () -> {
      List<ILoggingEvent> mdmClientEvents = loggedBy(MdmClient.class, Level.DEBUG, () ->
          restTemplate.getForEntity("/commodities?q=dog", CommoditySearchResponse.class));

      assertThat(mdmClientEvents).isEmpty();
    });

    assertThat(tokenClientEvents).isEmpty();
  }

  private HttpRequest searchRequest(String term) {
    return request().withMethod("GET").withPath(SEARCH_PATH).withQueryStringParameter("q", term);
  }

  private void stubSearchAnswering(String term, int status) {
    usingStub().when(searchRequest(term)).respond(response().withStatusCode(status));
  }

  private void stubSearch(String term, String fixture) {
    stubMdmGet(searchRequest(term), fixture);
  }

  private static CommoditySpecies species(String latinName, String commonName) {
    return CommoditySpecies.builder().latinName(latinName).commonName(commonName).build();
  }
}
