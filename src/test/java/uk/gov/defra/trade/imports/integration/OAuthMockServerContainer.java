package uk.gov.defra.trade.imports.integration;

import org.testcontainers.containers.GenericContainer;
import uk.gov.defra.trade.imports.testsupport.ContainerImages;

class OAuthMockServerContainer extends GenericContainer<OAuthMockServerContainer> {

  OAuthMockServerContainer() {
    super(ContainerImages.named("mock-oauth2-server"));
    withExposedPorts(8080);
  }
}
