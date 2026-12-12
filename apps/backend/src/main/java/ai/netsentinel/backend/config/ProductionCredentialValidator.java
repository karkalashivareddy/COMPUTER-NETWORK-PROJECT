package ai.netsentinel.backend.config;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Fails production startup when service credentials are absent, weak, reused, or demo seeding is enabled. */
@Component
@Profile({ "prod", "production" })
public class ProductionCredentialValidator {

    private static final Set<String> KNOWN_WEAK = Set.of(
            "password", "password123", "admin", "admin123", "secret", "changeme", "change-me",
            "netsentinel-dev-only", "neo4j", "clickhouse", "test", "demo");
    private static final List<String> WEAK_MARKERS = List.of(
            "dev-only", "change-me", "changeme", "example", "placeholder", "your-password");

    public ProductionCredentialValidator(
            @Value("${spring.neo4j.authentication.password:}") String neo4jPassword,
            @Value("${netsentinel.clickhouse-password:}") String clickHousePassword,
            @Value("${netsentinel.bootstrap-admin-password:}") String bootstrapAdminPassword,
            @Value("${netsentinel.dev-seed:false}") boolean devSeed) {
        if (devSeed) {
            throw new IllegalStateException("Production profile requires NETSENTINEL_DEV_SEED=false.");
        }
        requireSafe("NEO4J_PASSWORD", neo4jPassword);
        requireSafe("CLICKHOUSE_PASSWORD", clickHousePassword);
        requireSafe("NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD", bootstrapAdminPassword);
        if (new java.util.HashSet<>(List.of(normalize(neo4jPassword), normalize(clickHousePassword),
                normalize(bootstrapAdminPassword))).size() != 3) {
            throw new IllegalStateException("Production service and bootstrap credentials must be distinct.");
        }
    }

    private static void requireSafe(String name, String value) {
        String normalized = normalize(value);
        boolean weak = normalized.length() < 16
                || KNOWN_WEAK.contains(normalized)
                || WEAK_MARKERS.stream().anyMatch(normalized::contains)
                || normalized.matches("(.)\\1{15,}");
        if (weak) {
            throw new IllegalStateException("Production requires a unique, strong value for " + name + ".");
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
