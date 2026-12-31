package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;
import uk.gov.defra.trade.imports.testsupport.JsonBodies;

class ErrorBodiesIT extends IntegrationBase {

  private static final String SEARCH_PATH = "/mdm-service/mdm/trade/product/search";
  private static final String TRACE_HEADER = "x-cdp-request-id";

  @Autowired
  private TestRestTemplate restTemplate;

  @BeforeEach
  void stubTheToken() {
    stubTradeAuthToken();
  }

  @Test
  void speciesCheckWithABlankLatinName_shouldAnswerTheValidationProblemNamingTheField() {
    ResponseEntity<String> response =
        postSpeciesCheck("{\"lines\":[{\"code\":\"0102\",\"latinName\":\" \"}]}", "trace-400");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertStrictMatch("""
        {
          "type": "https://api.cdp.defra.cloud/problems/validation-error",
          "title": "Validation Error",
          "status": 400,
          "detail": "Validation failed for one or more fields",
          "instance": "/commodities/species-check",
          "traceId": "trace-400",
          "errors": {"lines[0].latinName": "must not be blank"}
        }
        """, response);
  }

  @Test
  void speciesCheckWithABodyThatIsNotJson_shouldAnswerTheBadRequestProblem() {
    ResponseEntity<String> response = postSpeciesCheck("{", "trace-unreadable");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertStrictMatch("""
        {
          "type": "https://api.cdp.defra.cloud/problems/bad-request",
          "title": "Bad Request",
          "status": 400,
          "detail": "The request is not valid",
          "instance": "/commodities/species-check",
          "traceId": "trace-unreadable"
        }
        """, response);
  }

  @Test
  void searchWithANegativePage_shouldAnswerTheBadRequestProblem() {
    ResponseEntity<String> response = get("/commodities?q=dog&page=-1", "trace-page");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertStrictMatch("""
        {
          "type": "https://api.cdp.defra.cloud/problems/bad-request",
          "title": "Bad Request",
          "status": 400,
          "detail": "The request is not valid",
          "instance": "/commodities",
          "traceId": "trace-page"
        }
        """, response);
  }

  @Test
  void searchWithAPageThatIsNotANumber_shouldAnswerTheBadRequestProblem() {
    ResponseEntity<String> response = get("/commodities?q=dog&page=first", "trace-type");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertStrictMatch("""
        {
          "type": "https://api.cdp.defra.cloud/problems/bad-request",
          "title": "Bad Request",
          "status": 400,
          "detail": "The request is not valid",
          "instance": "/commodities",
          "traceId": "trace-type"
        }
        """, response);
  }

  @Test
  void unknownPath_shouldAnswerTheNotFoundErrorBody() {
    ResponseEntity<String> response = restTemplate.getForEntity("/no-such-path", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    JsonBodies.strictExceptFieldMatching("timestamp", "\\d{4}-\\d{2}-\\d{2}T.+").assertIsMatch("""
        {
          "timestamp": "2026-01-01T00:00:00.000+00:00",
          "status": 404,
          "error": "Not Found",
          "path": "/no-such-path"
        }
        """, response.getBody());
  }

  @Test
  void searchWhileMdmFails_shouldAnswerTheInternalErrorProblem() {
    stubSearchAnswering("fox", 500);

    ResponseEntity<String> response = get("/commodities?q=fox", "trace-500");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertStrictMatch("""
        {
          "type": "https://api.cdp.defra.cloud/problems/internal-error",
          "title": "Internal Server Error",
          "status": 500,
          "detail": "An unexpected error occurred. Please try again later.",
          "instance": "/commodities",
          "traceId": "trace-500"
        }
        """, response);
  }

  @Test
  void searchWhileMdmIsDown_shouldAnswerTheServiceUnavailableProblem() {
    stubSearchAnswering("fox", 503);

    ResponseEntity<String> response = get("/commodities?q=fox", "trace-503");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertStrictMatch("""
        {
          "type": "https://api.cdp.defra.cloud/problems/service-unavailable",
          "title": "Service Unavailable",
          "status": 503,
          "detail": "Reference data is unavailable. Please try again later.",
          "instance": "/commodities",
          "traceId": "trace-503"
        }
        """, response);
  }

  private ResponseEntity<String> get(String path, String traceId) {
    return restTemplate.exchange(
        path, HttpMethod.GET, new HttpEntity<>(tracedHeaders(traceId)), String.class);
  }

  private ResponseEntity<String> postSpeciesCheck(String body, String traceId) {
    HttpHeaders headers = tracedHeaders(traceId);
    headers.setContentType(MediaType.APPLICATION_JSON);
    return restTemplate.postForEntity(
        "/commodities/species-check", new HttpEntity<>(body, headers), String.class);
  }

  private static HttpHeaders tracedHeaders(String traceId) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(TRACE_HEADER, traceId);
    return headers;
  }

  private static void assertStrictMatch(String expected, ResponseEntity<String> response) {
    JsonAssert.comparator(JsonCompareMode.STRICT).assertIsMatch(expected, response.getBody());
  }

  private void stubSearchAnswering(String term, int status) {
    usingStub()
        .when(request().withMethod("GET").withPath(SEARCH_PATH).withQueryStringParameter("q", term))
        .respond(response().withStatusCode(status));
  }
}
