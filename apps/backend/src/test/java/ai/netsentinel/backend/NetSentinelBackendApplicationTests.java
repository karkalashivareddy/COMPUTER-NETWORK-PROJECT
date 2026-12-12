package ai.netsentinel.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.clickhouse.ClickHouseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;
import ai.netsentinel.backend.telemetry.IngestionRequest;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Testcontainers
class NetSentinelBackendApplicationTests {
	@Container
	private static final ClickHouseContainer CLICKHOUSE = new ClickHouseContainer(
			DockerImageName.parse("clickhouse/clickhouse-server:25.8"))
				.withDatabaseName("netsentinel")
				.withUsername("netsentinel")
				.withPassword("netsentinel-test-only");

	@DynamicPropertySource
	static void clickHouseProperties(DynamicPropertyRegistry registry) {
		CLICKHOUSE.start();
		registry.add("netsentinel.clickhouse-url", CLICKHOUSE::getJdbcUrl);
		registry.add("netsentinel.clickhouse-username", CLICKHOUSE::getUsername);
		registry.add("netsentinel.clickhouse-password", CLICKHOUSE::getPassword);
	}

	private final JdbcTemplate clickHouse;
	@Autowired
	private ai.netsentinel.backend.telemetry.TelemetryService telemetry;

	NetSentinelBackendApplicationTests(@Qualifier("clickHouseJdbcTemplate") JdbcTemplate clickHouse) {
		this.clickHouse = clickHouse;
	}

	@Test
	void contextLoads() {
	}

	@Test
	void clickHouseSchemaIsCreatedInTheIsolatedTestDatabase() {
		Long exists = clickHouse.queryForObject(
				"SELECT count() FROM system.tables WHERE database = 'netsentinel' AND name = 'normalized_events'",
				Long.class);
		assertThat(exists).isEqualTo(1L);
	}

	@Test
	void telemetryIngestPersistsServerDerivedProvenanceInRawAndNormalizedTables() {
		String eventId = "clickhouse-it-event-001";
		IngestionRequest.EventInput event = new IngestionRequest.EventInput(
				eventId,
				"caller-controlled-source",
				"dev-edge-r1",
				"eth1",
				"neighbor 192.0.2.2 state changed to down password=not-a-real-secret",
				Instant.now(),
				EventCategory.ROUTING,
				"OSPF",
				Severity.ERROR,
				"OSPF_ADJACENCY_DOWN",
				"OSPF neighbor down",
				"clickhouse-integration",
				Map.of("integration", true),
				"LOCAL0",
				16);
		IngestionRequest request = new IngestionRequest(
				List.of(event), "CALLER_PROVENANCE", OperatingMode.REPLAY, "caller-run-id");

		var accepted = telemetry.ingest(request, "integration-operator");

		assertThat(accepted.accepted()).isEqualTo(1);
		Map<String, Object> normalized = clickHouse.queryForMap(
				"SELECT source_id, provenance, mode, experiment_id FROM netsentinel.normalized_events FINAL WHERE event_id = ?",
				eventId);
		Map<String, Object> raw = clickHouse.queryForMap(
				"SELECT source_id, provenance, mode, raw_message FROM netsentinel.raw_logs FINAL WHERE event_id = ?",
				eventId);

		assertThat(normalized).containsEntry("source_id", "user:integration-operator")
				.containsEntry("provenance", "AUTHENTICATED_SESSION_API")
				.containsEntry("mode", "REPLAY")
				.containsEntry("experiment_id", "");
		assertThat(raw).containsEntry("source_id", "user:integration-operator")
				.containsEntry("provenance", "AUTHENTICATED_SESSION_API")
				.containsEntry("mode", "REPLAY");
		assertThat(raw.get("raw_message").toString()).doesNotContain("not-a-real-secret");
	}

}
