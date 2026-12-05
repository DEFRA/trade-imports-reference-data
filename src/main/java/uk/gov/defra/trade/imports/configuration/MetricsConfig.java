package uk.gov.defra.trade.imports.configuration;

import io.micrometer.core.aop.CountedAspect;
import io.micrometer.core.aop.TimedAspect;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.util.NamedThreadFactory;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.cloudwatchlogs.emf.config.EnvironmentConfigurationProvider;
import software.amazon.cloudwatchlogs.emf.environment.Environments;
import software.amazon.cloudwatchlogs.emf.exception.InvalidNamespaceException;
import software.amazon.cloudwatchlogs.emf.logger.MetricsLogger;
import software.amazon.cloudwatchlogs.emf.util.Validator;
import uk.gov.defra.trade.imports.logging.LogFields;
import uk.gov.defra.trade.imports.logging.NamedValuesText;
import uk.gov.defra.trade.imports.metrics.EmfMeterRegistry;

/**
 * The meter registry that publishes to CloudWatch when {@code aws.emf.enabled} is true, a startup
 * log line saying publishing is off when it is not, and the aspects that record {@code @Timed} and
 * {@code @Counted} methods.
 */
@Slf4j
@Configuration
public class MetricsConfig {

  @Bean
  @ConditionalOnProperty(name = "aws.emf.enabled", havingValue = "true")
  EmfMeterRegistry emfMeterRegistry(
      @Value("${aws.emf.namespace}") String namespace,
      @Value("${aws.emf.step}") Duration step,
      @Value("${aws.emf.environment:}") Environments environment) {
    try {
      Validator.validateNamespace(namespace);
    } catch (InvalidNamespaceException e) {
      throw new IllegalStateException(
          "aws.emf.namespace is not a valid CloudWatch namespace: " + e.getMessage(), e);
    }
    if (environment != null) {
      EnvironmentConfigurationProvider.getConfig().setEnvironmentOverride(environment);
      log.atInfo()
          .addKeyValue(LogFields.TENANT_MESSAGE, NamedValuesText.of("environment", environment))
          .log("Writing metrics to the EMF environment");
    }
    EmfMeterRegistry emfRegistry =
        new EmfMeterRegistry(namespace, step, Clock.SYSTEM, MetricsLogger::new);
    emfRegistry.start(new NamedThreadFactory("emf-meter-registry"));
    log.atInfo()
        .addKeyValue(
            LogFields.TENANT_MESSAGE, NamedValuesText.of("namespace", namespace, "step", step))
        .log("Publishing metrics to CloudWatch");
    return emfRegistry;
  }

  @Bean
  @ConditionalOnExpression("!'${aws.emf.enabled:false}'.equalsIgnoreCase('true')")
  ApplicationRunner emfPublishingOffLog() {
    return args -> log.info("Not publishing metrics to CloudWatch: aws.emf.enabled is not true");
  }

  @Bean
  TimedAspect timedAspect(MeterRegistry meterRegistry) {
    log.atDebug()
        .addKeyValue(
            LogFields.TENANT_MESSAGE,
            NamedValuesText.of("meterRegistry", meterRegistry.getClass().getSimpleName()))
        .log("Creating TimedAspect");
    return new TimedAspect(meterRegistry);
  }

  @Bean
  CountedAspect countedAspect(MeterRegistry meterRegistry) {
    return new CountedAspect(meterRegistry);
  }
}
