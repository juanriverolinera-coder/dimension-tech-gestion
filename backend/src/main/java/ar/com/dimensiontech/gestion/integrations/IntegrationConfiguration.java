package ar.com.dimensiontech.gestion.integrations;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableConfigurationProperties(IntegrationProperties.class)
@EnableScheduling
public class IntegrationConfiguration {
}
