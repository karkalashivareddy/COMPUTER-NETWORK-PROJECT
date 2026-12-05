package ai.netsentinel.backend.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "netsentinel.properties")
public record AppProperties(
        String clickhouseUrl,
        String clickhouseUsername,
        String clickhousePassword,
        String mlServiceUrl,
        boolean devSeed,
        String bootstrapAdminPassword,
        String publicOrigin,
        boolean labControlEnabled,
        Duration sessionTimeout,
        int ingestionMaxBatch,
        int queryMaxRows,
        int retentionDays) {

    public AppProperties {
        if (ingestionMaxBatch <= 0 || ingestionMaxBatch > 5000) {
            ingestionMaxBatch = 500;
        }
        if (queryMaxRows <= 0 || queryMaxRows > 10000) {
            queryMaxRows = 1000;
        }
        if (retentionDays <= 0 || retentionDays > 3650) {
            retentionDays = 90;
        }
    }
}
