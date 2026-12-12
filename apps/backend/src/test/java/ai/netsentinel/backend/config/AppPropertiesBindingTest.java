package ai.netsentinel.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.MapPropertySource;

class AppPropertiesBindingTest {

    @Test
    void applicationYamlBindsClickHouseUrlAndFalseDevSeedByDefault() {
        runner(Map.of("CLICKHOUSE_URL", "jdbc:clickhouse://db.example:8123/netsentinel"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AppProperties properties = context.getBean(AppProperties.class);
                    assertThat(properties.clickhouseUrl()).isEqualTo("jdbc:clickhouse://db.example:8123/netsentinel");
                    assertThat(properties.devSeed()).isFalse();
                    assertThat(context.getEnvironment().getProperty("server.servlet.session.cookie.name"))
                            .isEqualTo("NS_SESSION");
                    assertThat(context.getEnvironment().getProperty("springdoc.api-docs.enabled", Boolean.class))
                            .isFalse();
                    assertThat(context.getEnvironment().getProperty("springdoc.swagger-ui.enabled", Boolean.class))
                            .isFalse();
                });
    }

    @Test
    void explicitDevelopmentSeedEnvironmentVariableBindsToAppProperties() {
        runner(Map.of("NETSENTINEL_DEV_SEED", "true"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AppProperties.class).devSeed()).isTrue();
                });
    }

    @Test
    void productionProfilesDisableDocsRequireSecureCookiesAndLimitActuator() throws Exception {
        var loader = new YamlPropertySourceLoader();
        for (String profile : new String[] { "prod", "production" }) {
            var source = loader.load(profile, new ClassPathResource("application-" + profile + ".yml")).get(0);
            assertThat(source.getProperty("springdoc.api-docs.enabled")).isEqualTo(false);
            assertThat(source.getProperty("springdoc.swagger-ui.enabled")).isEqualTo(false);
            assertThat(source.getProperty("server.servlet.session.cookie.secure")).isEqualTo(true);
            assertThat(source.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health");
        }
    }

    private static ApplicationContextRunner runner(Map<String, Object> environmentVariables) {
        return new ApplicationContextRunner()
                .withUserConfiguration(PropertiesConfiguration.class)
                .withInitializer(context -> {
                    try {
                        var yamlSources = new YamlPropertySourceLoader()
                                .load("application", new ClassPathResource("application.yml"));
                        yamlSources.forEach(context.getEnvironment().getPropertySources()::addLast);
                    } catch (Exception ex) {
                        throw new IllegalStateException("Could not load application.yml for property test.", ex);
                    }
                    context.getEnvironment().getPropertySources()
                            .addFirst(new MapPropertySource("testEnvironment", environmentVariables));
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppProperties.class)
    static class PropertiesConfiguration {
    }
}
