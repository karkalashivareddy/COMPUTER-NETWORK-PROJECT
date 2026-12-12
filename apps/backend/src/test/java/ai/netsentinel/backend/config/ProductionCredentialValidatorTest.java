package ai.netsentinel.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;

class ProductionCredentialValidatorTest {

    private ApplicationContextRunner productionContext(String... properties) {
        return new ApplicationContextRunner()
                .withUserConfiguration(ProductionCredentialValidator.class)
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("production"))
                .withPropertyValues(properties);
    }

    @Test
    void productionStartupRejectsMissingCredentialsWithoutDisclosingValues() {
        productionContext("netsentinel.dev-seed=false")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("NEO4J_PASSWORD");
                    assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()).getMessage())
                            .doesNotContain("netsentinel-dev-only");
                });
    }

    @Test
    void productionStartupRejectsKnownWeakAndReusedCredentials() {
        productionContext(
                "spring.neo4j.authentication.password=netsentinel-dev-only",
                "netsentinel.clickhouse-password=not-the-dev-value-123456",
                "netsentinel.bootstrap-admin-password=another-distinct-secret-1234",
                "netsentinel.dev-seed=false")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("NEO4J_PASSWORD");
                });

        productionContext(
                "spring.neo4j.authentication.password=distinct-neo4j-secret-123456",
                "netsentinel.clickhouse-password=distinct-clickhouse-secret-1234",
                "netsentinel.bootstrap-admin-password=distinct-clickhouse-secret-1234",
                "netsentinel.dev-seed=false")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("must be distinct");
                });
    }

    @Test
    void productionStartupRejectsDevelopmentSeed() {
        productionContext(
                "spring.neo4j.authentication.password=distinct-neo4j-secret-123456",
                "netsentinel.clickhouse-password=distinct-clickhouse-secret-1234",
                "netsentinel.bootstrap-admin-password=distinct-admin-secret-123456",
                "netsentinel.dev-seed=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("NETSENTINEL_DEV_SEED=false");
                });
    }

    @Test
    void productionStartupAcceptsDistinctStrongCredentialsWhenSeedingIsOff() {
        productionContext(
                "spring.neo4j.authentication.password=distinct-neo4j-secret-123456",
                "netsentinel.clickhouse-password=distinct-clickhouse-secret-1234",
                "netsentinel.bootstrap-admin-password=distinct-admin-secret-123456",
                "netsentinel.dev-seed=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ProductionCredentialValidator.class);
                });
    }
}
