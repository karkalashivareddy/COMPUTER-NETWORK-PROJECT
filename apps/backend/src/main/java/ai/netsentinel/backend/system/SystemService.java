package ai.netsentinel.backend.system;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.config.AppProperties;
import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.ml.MlClient;
import ai.netsentinel.backend.telemetry.TelemetryRepository;
import ai.netsentinel.backend.topology.TopologyRepository;

@Service
public class SystemService {

    private final Neo4jClient neo4j;
    private final TelemetryRepository telemetry;
    private final MlClient ml;
    private final TopologyRepository topology;
    private final IncidentRepository incidents;
    private final AppProperties properties;

    public SystemService(Neo4jClient neo4j, TelemetryRepository telemetry, MlClient ml, TopologyRepository topology,
            IncidentRepository incidents, AppProperties properties) {
        this.neo4j = neo4j;
        this.telemetry = telemetry;
        this.ml = ml;
        this.topology = topology;
        this.incidents = incidents;
        this.properties = properties;
    }

    public Map<String, Object> health() {
        List<String> warnings = new ArrayList<>();
        Map<String, Object> dependencies = new LinkedHashMap<>();

        long neoStart = System.nanoTime();
        boolean neo4jUp;
        try {
            neo4j.query("RETURN 1 AS ok").fetch().one();
            neo4jUp = true;
        } catch (RuntimeException ex) {
            neo4jUp = false;
            warnings.add("Neo4j is unavailable: " + ex.getMessage());
        }
        dependencies.put("neo4j", Map.of("status", neo4jUp ? "UP" : "DOWN",
                "latencyMs", elapsedMs(neoStart), "role", "AUTHORITATIVE_TOPOLOGY_INCIDENTS_AUDIT",
                "semantics", "UP means a Cypher round-trip succeeded just now."));

        long chStart = System.nanoTime();
        boolean clickhouseUp = telemetry.ping();
        if (!clickhouseUp) {
            warnings.add("ClickHouse is unavailable; telemetry, timeline and verification queries are OFFLINE.");
        }
        dependencies.put("clickhouse", Map.of("status", clickhouseUp ? "UP" : "DOWN",
                "latencyMs", elapsedMs(chStart), "role", "AUTHORITATIVE_TELEMETRY",
                "semantics", "UP means SELECT 1 succeeded just now."));

        Map<String, Object> mlHealth;
        boolean mlUp;
        try {
            mlUp = ml.isReady();
            mlHealth = ml.health();
        } catch (RuntimeException ex) {
            mlUp = false;
            mlHealth = Map.of("available", false, "error", String.valueOf(ex.getMessage()));
        }
        if (!mlUp) {
            warnings.add("ML service is not ready; diagnoses run rule-only and are marked DEGRADED.");
        }
        dependencies.put("ml", Map.of("status", mlUp ? "READY" : "UNAVAILABLE", "role", "MODEL_INFERENCE",
                "semantics", "READY means the model artifact loaded and /ready reported ready.", "detail", mlHealth));

        boolean labEnabled = properties.labControlEnabled();
        dependencies.put("labControl", Map.of(
                "status", labEnabled ? "CONFIGURED_UNVERIFIED" : "UNAVAILABLE",
                "role", "RECOVERY_EXECUTION",
                "semantics", labEnabled
                        ? "Configuration flag is enabled, but this build ships no live control adapter; execution is refused until one is installed."
                        : "Live Containerlab control is disabled. Live fault injection and recovery execution are BLOCKED; no success is claimed."));

        Map<String, Object> summary = null;
        List<Object> modes = List.of();
        Instant latestObservation = null;
        if (clickhouseUp) {
            try {
                summary = telemetry.summary(60);
                if (summary.get("modes") instanceof List<?> list) {
                    modes = new ArrayList<>(list);
                }
                if (summary.get("latestObservation") instanceof Instant instant) {
                    latestObservation = instant;
                }
            } catch (RuntimeException ex) {
                warnings.add("ClickHouse telemetry summary failed: " + ex.getMessage());
            }
        }

        Map<String, Object> counts;
        if (neo4jUp) {
            try {
                counts = topology.counts();
            } catch (RuntimeException ex) {
                counts = Map.of();
                warnings.add("Topology counts failed: " + ex.getMessage());
            }
        } else {
            counts = Map.of();
        }

        String overall;
        if (!neo4jUp) {
            overall = "UNAVAILABLE";
        } else if (!clickhouseUp || !mlUp) {
            overall = "DEGRADED";
        } else {
            overall = "UP";
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", overall);
        result.put("generatedAt", Instant.now());
        result.put("dependencies", dependencies);
        result.put("topologyCounts", counts);
        result.put("telemetryWindowMinutes", 60);
        result.put("telemetryModes", modes);
        result.put("latestObservation", latestObservation);
        result.put("dataSourceSemantics",
                "Every value is a live probe or a stored DB read made for this request. No metric is synthesized.");
        result.put("warnings", warnings);
        result.put("lab", Map.of(
                "status", labEnabled ? "CONFIGURED_UNVERIFIED" : "BLOCKED",
                "reason", labEnabled
                        ? "No live control adapter is configured in this build."
                        : "Docker Desktop WSL integration / Containerlab execution is not available in this environment.",
                "liveEvidenceAvailable", false));
        return result;
    }

    public Map<String, Object> overview() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generatedAt", Instant.now());
        result.put("incidents", incidents.stats());
        result.put("health", health());
        return result;
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);
    }
}
