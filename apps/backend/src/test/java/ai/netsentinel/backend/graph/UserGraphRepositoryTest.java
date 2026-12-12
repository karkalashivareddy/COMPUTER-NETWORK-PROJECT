package ai.netsentinel.backend.graph;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.neo4j.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class UserGraphRepositoryTest {

    @Container
    private static final Neo4jContainer NEO4J = new Neo4jContainer(DockerImageName.parse("neo4j:5.26"));

    private static Driver driver;
    private UserGraphRepository users;
    private Neo4jClient neo4j;

    @BeforeAll
    static void connect() {
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
    }

    @AfterAll
    static void closeDriver() {
        if (driver != null) driver.close();
    }

    @BeforeEach
    void clearDatabase() {
        neo4j = Neo4jClient.create(driver);
        PasswordEncoder encoder = new BCryptPasswordEncoder(4);
        users = new UserGraphRepository(neo4j, encoder);
        neo4j.query("MATCH (n) DETACH DELETE n").run();
    }

    @Test
    void repeatedBootstrapDoesNotResetPasswordEnabledStateOrRoles() {
        assertThat(users.createUserIfAbsent("bootstrap-1", "bootstrap@example.test", "Original", "first-password",
                "VIEWER")).isTrue();
        assertThat(users.createUserIfAbsent("bootstrap-2", "bootstrap@example.test", "Changed", "second-password",
                "ADMIN")).isFalse();

        UserGraphRepository.UserRecord user = users.findByEmail("bootstrap@example.test").orElseThrow();
        assertThat(user.id()).isEqualTo("bootstrap-1");
        assertThat(user.displayName()).isEqualTo("Original");
        assertThat(user.enabled()).isTrue();
        assertThat(user.roles()).containsExactly("VIEWER");
        PasswordEncoder encoder = new BCryptPasswordEncoder(4);
        assertThat(encoder.matches("first-password", user.passwordHash())).isTrue();
        assertThat(encoder.matches("second-password", user.passwordHash())).isFalse();
    }
}
