package ai.netsentinel.backend.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(AppProperties.class)
public class ApplicationConfig {

    @Bean
    ObjectMapper objectMapper() {
        return JsonMapper.builder()
                .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
    }

    @Bean
    OpenAPI netSentinelOpenApi() {
        return new OpenAPI().info(new Info()
                .title("NetSentinel AI API")
                .version("v1")
                .description("Network telemetry, topology-aware diagnosis, incident and recovery operations. "
                        + "All timestamps are UTC. Operating mode is explicitly returned with operational data."));
    }
}
