package ai.netsentinel.backend.graph;

import java.util.Map;

import org.neo4j.driver.types.Node;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Repository;

import org.springframework.data.neo4j.core.Neo4jClient;

@Repository
public class UserGraphRepository {

    private final Neo4jClient neo4j;
    private final PasswordEncoder passwordEncoder;

    public UserGraphRepository(Neo4jClient neo4j, PasswordEncoder passwordEncoder) {
        this.neo4j = neo4j;
        this.passwordEncoder = passwordEncoder;
    }

    public void mergeRole(String role) {
        neo4j.query("MERGE (r:Role {name:$role})").bind(role).to("role").run();
    }

    public boolean createUserIfAbsent(String id, String email, String displayName, String rawPassword, String... roles) {
        String hash = passwordEncoder.encode(rawPassword);
        return neo4j.query("""
                MERGE (u:User {email:$email})
                ON CREATE SET u.id = $id, u.displayName=$displayName, u.passwordHash=$hash,
                    u.enabled=true, u.createdAt=datetime(), u.updatedAt=datetime(), u.bootstrapPending=true
                WITH u, coalesce(u.bootstrapPending, false) AS created
                REMOVE u.bootstrapPending
                FOREACH (roleName IN CASE WHEN created THEN $roles ELSE [] END |
                    MERGE (r:Role {name:roleName})
                    MERGE (u)-[:HAS_ROLE]->(r)
                )
                RETURN created AS created
                """)
                .bindAll(Map.of("id", id, "email", email, "displayName", displayName, "hash", hash))
                .bind(java.util.List.of(roles)).to("roles")
                .fetch().one().map(row -> Boolean.TRUE.equals(row.get("created"))).orElse(false);
    }

    public java.util.Optional<UserRecord> findByEmail(String email) {
        return neo4j.query("""
                MATCH (u:User {email:$email})
                OPTIONAL MATCH (u)-[:HAS_ROLE]->(r:Role)
                RETURN u, collect(r.name) AS roles
                """)
                .bind(email).to("email")
                .fetch()
                .one()
                .map(row -> {
                    Node u = (Node) row.get("u");
                    @SuppressWarnings("unchecked")
                    java.util.List<String> roles = (java.util.List<String>) row.get("roles");
                    return new UserRecord(
                            u.get("id").asString(),
                            u.get("email").asString(),
                            u.get("displayName").asString(),
                            u.get("passwordHash").asString(),
                            u.get("enabled").asBoolean(true),
                            roles);
                });
    }

    public java.util.Optional<UserView> findView(String email) {
        return findByEmail(email).map(u -> new UserView(u.id(), u.email(), u.displayName(), u.roles()));
    }

    public long countUsers() {
        return neo4j.query("MATCH (u:User) RETURN count(u) AS count")
                .fetch().one().map(m -> ((Number) m.get("count")).longValue()).orElse(0L);
    }

    public java.util.List<UserView> listUsers() {
        return neo4j.query("""
                MATCH (u:User)
                OPTIONAL MATCH (u)-[:HAS_ROLE]->(r:Role)
                RETURN u, collect(r.name) AS roles ORDER BY u.email
                """).fetch().all().stream().map(row -> {
                    Node u = (Node) row.get("u");
                    @SuppressWarnings("unchecked")
                    java.util.List<String> roles = (java.util.List<String>) row.get("roles");
                    return new UserView(u.get("id").asString(), u.get("email").asString(),
                            u.get("displayName").asString(), roles);
                }).toList();
    }

    public record UserRecord(String id, String email, String displayName, String passwordHash, boolean enabled,
            java.util.List<String> roles) {
    }

    public record UserView(String id, String email, String displayName, java.util.List<String> roles) {
    }
}
