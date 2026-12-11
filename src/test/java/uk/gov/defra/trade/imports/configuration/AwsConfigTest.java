package uk.gov.defra.trade.imports.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.StsClientBuilder;
import software.amazon.awssdk.services.sts.model.GetWebIdentityTokenRequest;
import software.amazon.awssdk.services.sts.model.GetWebIdentityTokenResponse;

class AwsConfigTest {

  @Test
  void getWebIdentityToken_whenStsIssuesAToken_returnsItAndLogsWhenItWasIssued() {
    StsClient stsClient = mock(StsClient.class);
    when(stsClient.getWebIdentityToken(any(GetWebIdentityTokenRequest.class)))
        .thenReturn(GetWebIdentityTokenResponse.builder().webIdentityToken("token-1").build());
    AwsConfig awsConfig = new AwsConfig();
    ReflectionTestUtils.setField(awsConfig, "region", "eu-west-2");
    ReflectionTestUtils.setField(awsConfig, "audience", "audience");
    ReflectionTestUtils.setField(awsConfig, "expiration", 300);
    List<String> tokens = new ArrayList<>();

    try (MockedStatic<StsClient> _ = stsClientBuilderReturning(stsClient)) {
      List<ILoggingEvent> events =
          loggedBy(AwsConfig.class, () -> tokens.add(awsConfig.getWebIdentityToken()));

      ILoggingEvent event = assertOneLine(events, Level.INFO, "STS WebIdentityToken issued");
      assertThat(keyValues(event).get("tenant.message").toString()).startsWith("issuedAt ");
    }

    assertThat(tokens).containsExactly("token-1");
  }

  private static MockedStatic<StsClient> stsClientBuilderReturning(StsClient stsClient) {
    StsClientBuilder builder = mock(StsClientBuilder.class, RETURNS_SELF);
    when(builder.build()).thenReturn(stsClient);
    MockedStatic<StsClient> sts = mockStatic(StsClient.class);
    sts.when(StsClient::builder).thenReturn(builder);
    return sts;
  }
}
