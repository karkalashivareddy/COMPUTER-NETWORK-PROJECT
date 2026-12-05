package ai.netsentinel.backend.audit;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.neo4j.driver.types.Node;
import org.slf4j.MDC;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

@Service
public class AuditService {

    private final Neo4jClient neo4j;
    private final ObjectMapper objectMapper;

    public AuditService(Neo4jClient neo4j, ObjectMapper objectMapper) {
        this.neo4j = neo4j;
        this.objectMapper = objectMapper;
    }

    public void record(String action, String resourceType, String resourceId, String outcome, Map<String, Object> details) {
        String actor = currentActor();
        // Neo4j properties cannot hold maps; store the detail payload as JSON.
        String detailsJson = objectMapper.writeValueAsString(details == null ? Map.of() : details);
        try {
            neo4j.query("""
                    CREATE (a:AuditEvent {
                      id:$id, actor:$actor, action:$action, resourceType:$resourceType, resourceId:$resourceId,
                      outcome:$outcome, details:$details, correlationId:$correlationId, occurredAt:datetime()
                    })
                    """)
                    .bind(UUID.randomUUID().toString()).to("id")
                    .bind(actor).to("actor")
                    .bind(action).to("action")
                    .bind(resourceType).to("resourceType")
                    .bind(resourceId == null ? "" : resourceId).to("resourceId")
                    .bind(outcome).to("outcome")
                    .bind(detailsJson).to("details")
                    .bind(MDC.get("correlationId") == null ? "" : MDC.get("correlationId")).to("correlationId")
                    .run();
        } catch (RuntimeException ex) {
            // Audit failure must be visible, but must not hide the original operation result.
            org.slf4j.LoggerFactory.getLogger(AuditService.class)
                    .error("Failed to persist audit action={} resource={}:{}", action, resourceType, resourceId, ex);
        }
    }

    public List<Map<String, Object>> recent(int limit) {
        return neo4j.query("""
                MATCH (a:AuditEvent) RETURN a ORDER BY a.occurredAt DESC LIMIT $limit
                """).bind(Math.min(500, Math.max(1, limit))).to("limit").fetch().all().stream().map(row -> {
                    Node a = (Node) row.get("a");
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", text(a, "id"));
                    m.put("actor", text(a, "actor"));
                    m.put("action", text(a, "action"));
                    m.put("resourceType", text(a, "resourceType"));
                    m.put("resourceId", text(a, "resourceId"));
                    m.put("outcome", text(a, "outcome"));
                    m.put("details", text(a, "details"));
                    m.put("correlationId", text(a, "correlationId"));
                    m.put("occurredAt", instant(a, "occurredAt"));
                    return m;
                }).toList();
    }

    private static String text(Node node, String key) {
        return node.containsKey(key) && !node.get(key).isNull() ? node.get(key).asString() : "";
    }

    private static Instant instant(Node node, String key) {
        if (!node.containsKey(key) || node.get(key).isNull()) {
            return null;
        }
        org.neo4j.driver.Value value = node.get(key);
        try {
            return value.asZonedDateTime().toInstant();
        } catch (RuntimeException ignored) {
            // Fall through.
        }
        try {
            return value.asLocalDateTime().toInstant(ZoneOffset.UTC);
        } catch (RuntimeException ignored) {
            // Fall through.
        }
        try {
            return OffsetDateTime.parse(value.asString()).toInstant();
        } catch (DateTimeParseException ex) {
            try {
                return Instant.parse(value.asString());
            } catch (DateTimeParseException ex2) {
                return null;
            }
        }
    }

    public static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || !authentication.isAuthenticated() ? "anonymous" : authentication.getName();
    }

    public static boolean hasRole(String role) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}
