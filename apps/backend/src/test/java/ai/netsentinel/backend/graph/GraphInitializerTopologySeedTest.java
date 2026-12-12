package ai.netsentinel.backend.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.neo4j.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import ai.netsentinel.backend.config.AppProperties;

@Testcontainers
class GraphInitializerTopologySeedTest {

    @Container
    private static final Neo4jContainer NEO4J = new Neo4jContainer(DockerImageName.parse("neo4j:5.26"));

    private static Driver driver;
    private Neo4jClient neo4j;
    private GraphInitializer initializer;

    @BeforeAll
    static void connect() {
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
    }

    @AfterAll
    static void closeDriver() {
        if (driver != null) driver.close();
    }

    @BeforeEach
    void initialize() {
        neo4j = Neo4jClient.create(driver);
        neo4j.query("MATCH (n) DETACH DELETE n").run();
        UserGraphRepository users = new UserGraphRepository(neo4j, new BCryptPasswordEncoder(4));
        AppProperties properties = new AppProperties(null, null, null, null, false, null, null, false,
                Duration.ofMinutes(30), 500, 1000, 90);
        initializer = new GraphInitializer(neo4j, users, properties);
        initializer.run(null);
        assertThat(read("MATCH (d:Device {id:'dev-edge-r1'}) RETURN d.observedState AS state")).isEqualTo("UNKNOWN");
    }

    @Test
    void reseedingDeclaredTopologyPreservesObservedDeviceInterfaceLinkServiceAndPeerState() {
        neo4j.query("""
                MATCH (d:Device {id:'dev-edge-r1'}), (i:Interface {id:'if-edge-r1-eth1'}),
                      (l:Link {id:'lnk-01'}), (s:Service {id:'svc-dns'}), (p:RoutingPeer {id:'peer-ospf-1'})
                SET d.observedState='DOWN', d.stateSource='COLLECTOR', d.mode='LIVE', d.updatedAt=datetime('2026-12-11T00:00:00Z'),
                    i.observedOperState='DOWN', i.stateSource='COLLECTOR', i.mode='LIVE', i.updatedAt=datetime('2026-12-11T00:00:00Z'),
                    l.observedState='DOWN', l.stateSource='COLLECTOR', l.mode='LIVE', l.updatedAt=datetime('2026-12-11T00:00:00Z'),
                    s.observedState='DOWN', s.stateSource='PROBE', s.mode='LIVE', s.updatedAt=datetime('2026-12-11T00:00:00Z'),
                    p.observedState='DOWN', p.mode='LIVE', p.updatedAt=datetime('2026-12-11T00:00:00Z')
                """).run();

        // Force the declaration seed path again while leaving the observed inventory nodes intact.
        neo4j.query("MATCH (n:Network {id:'net-lab-001'}) DETACH DELETE n").run();
        initializer.run(null);

        assertState("MATCH (d:Device {id:'dev-edge-r1'}) RETURN d.observedState AS state", "DOWN");
        assertState("MATCH (d:Device {id:'dev-edge-r1'}) RETURN d.mode AS state", "LIVE");
        assertState("MATCH (i:Interface {id:'if-edge-r1-eth1'}) RETURN i.observedOperState AS state", "DOWN");
        assertState("MATCH (i:Interface {id:'if-edge-r1-eth1'}) RETURN i.mode AS state", "LIVE");
        assertState("MATCH (l:Link {id:'lnk-01'}) RETURN l.observedState AS state", "DOWN");
        assertState("MATCH (l:Link {id:'lnk-01'}) RETURN l.mode AS state", "LIVE");
        assertState("MATCH (s:Service {id:'svc-dns'}) RETURN s.observedState AS state", "DOWN");
        assertState("MATCH (s:Service {id:'svc-dns'}) RETURN s.mode AS state", "LIVE");
        assertState("MATCH (p:RoutingPeer {id:'peer-ospf-1'}) RETURN p.observedState AS state", "DOWN");
        assertState("MATCH (p:RoutingPeer {id:'peer-ospf-1'}) RETURN p.mode AS state", "LIVE");
        assertState("MATCH (d:Device {id:'dev-edge-r1'}) RETURN d.stateSource AS state", "COLLECTOR");
    }

    private String read(String query) {
        return neo4j.query(query).fetch().one().map(row -> (String) row.get("state")).orElse(null);
    }

    private void assertState(String query, String expected) {
        assertThat(read(query)).isEqualTo(expected);
    }
}
