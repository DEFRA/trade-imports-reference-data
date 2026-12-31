package uk.gov.defra.trade.imports.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.Parameter.param;
import static org.mockserver.model.ParameterBody.params;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import org.junit.jupiter.api.Test;
import org.mockserver.verify.VerificationTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;

@DirtiesContext(classMode = ClassMode.BEFORE_CLASS)
class MdmBearerTokenIT extends IntegrationBase {

  private static final String TOKEN_PATH = "/trade-auth/token";

  @Autowired
  private TestRestTemplate restTemplate;

  @Test
  void mdmCalls_shouldCarryTheBearerTokenFetchedOnceWithAClientCredentialsForm() {
    stubMdmCountriesResponse();
    stubMdmPortsResponse();

    assertThat(restTemplate.getForEntity("/countries", String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(restTemplate.getForEntity("/ports-of-entry", String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);

    usingStub().verify(
        request().withMethod("GET").withPath("/mdm-service/mdm/geo/countries")
            .withHeader(AUTHORIZATION, "Bearer test-token"),
        VerificationTimes.exactly(1));
    usingStub().verify(
        request().withMethod("GET").withPath("/mdm-service/mdm/trade/bcp/poes")
            .withHeader(AUTHORIZATION, "Bearer test-token"),
        VerificationTimes.exactly(1));
    usingStub().verify(
        request().withMethod("POST").withPath(TOKEN_PATH), VerificationTimes.exactly(1));
    usingStub().verify(
        request().withMethod("POST").withPath(TOKEN_PATH).withBody(params(
            param("grant_type", "client_credentials"),
            param("client_id", "test"),
            param("client_secret", "test_value"),
            param("scope", "default"))),
        VerificationTimes.exactly(1));
  }
}
