package uk.gov.defra.trade.imports.configuration;

import feign.Client;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeignClientConfig {

  @Bean
  Client feignClient(ProxyConfig proxyConfig) {
    return new Client.Proxied(null, null, proxyConfig.proxy());
  }
}
