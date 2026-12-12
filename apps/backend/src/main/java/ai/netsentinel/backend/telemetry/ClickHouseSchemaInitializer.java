package ai.netsentinel.backend.telemetry;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ai.netsentinel.backend.config.AppProperties;

@Component
@Order(2)
public class ClickHouseSchemaInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ClickHouseSchemaInitializer.class);
    private final JdbcTemplate jdbc;
    private final AppProperties properties;

    public ClickHouseSchemaInitializer(@Qualifier("clickHouseJdbcTemplate") JdbcTemplate jdbc, AppProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbc.execute("CREATE DATABASE IF NOT EXISTS netsentinel");
            for (String statement : statements(properties.retentionDays())) {
                jdbc.execute(statement);
            }
            log.info("ClickHouse schema ensured ({} statements, retention={} days)", statements(properties.retentionDays()).size(),
                    properties.retentionDays());
        } catch (Exception ex) {
            log.warn("ClickHouse initialization deferred: {} — telemetry APIs will report DEPENDENCY_UNAVAILABLE.",
                    ex.getMessage());
        }
    }

    private List<String> statements(int retentionDays) {
        List<String> sql = new ArrayList<>();
        String ttl = "TTL toDateTime(observed_at) + INTERVAL " + retentionDays + " DAY DELETE";

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.raw_logs (
                  event_id String,
                  source_id LowCardinality(String),
                  device_id LowCardinality(String),
                  observed_at DateTime64(3,'UTC'),
                  ingested_at DateTime64(3,'UTC'),
                  facility LowCardinality(String),
                  severity LowCardinality(String),
                  raw_message String,
                  schema_version UInt16,
                  provenance LowCardinality(String),
                  mode LowCardinality(String),
                  redaction_applied UInt8,
                  ingest_id String
                ) ENGINE = ReplacingMergeTree(ingested_at)
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (event_id)
                """ + ttl);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.normalized_events (
                  event_id String,
                  source_id LowCardinality(String),
                  device_id LowCardinality(String),
                  interface_id String,
                  observed_at DateTime64(3,'UTC'),
                  ingested_at DateTime64(3,'UTC'),
                  category LowCardinality(String),
                  protocol LowCardinality(String),
                  severity LowCardinality(String),
                  event_type LowCardinality(String),
                  message String,
                  template_id String,
                  attributes String,
                  schema_version UInt16,
                  correlation_id String,
                  experiment_id String,
                  provenance LowCardinality(String),
                  mode LowCardinality(String),
                  raw_ref String
                ) ENGINE = ReplacingMergeTree(ingested_at)
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (event_id)
                """ + ttl);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.probe_observations (
                  observation_id String,
                  probe_type LowCardinality(String),
                  source_id LowCardinality(String),
                  target String,
                  device_id LowCardinality(String),
                  interface_id String,
                  observed_at DateTime64(3,'UTC'),
                  ingested_at DateTime64(3,'UTC'),
                  success UInt8,
                  latency_ms Float64,
                  loss_pct Float64,
                  jitter_ms Float64,
                  detail String,
                  experiment_id String,
                  provenance LowCardinality(String),
                  mode LowCardinality(String)
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (observed_at, probe_type, target)
                """ + ttl);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.measurements (
                  measurement_id String,
                  source_id LowCardinality(String),
                  device_id LowCardinality(String),
                  interface_id String,
                  metric LowCardinality(String),
                  value Float64,
                  unit LowCardinality(String),
                  observed_at DateTime64(3,'UTC'),
                  ingested_at DateTime64(3,'UTC'),
                  experiment_id String,
                  provenance LowCardinality(String),
                  mode LowCardinality(String)
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (observed_at, device_id, metric)
                """ + ttl);

        // Additive migration for installations created before source identity was persisted for measurements.
        sql.add("ALTER TABLE netsentinel.measurements ADD COLUMN IF NOT EXISTS source_id LowCardinality(String) AFTER measurement_id");

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.feature_windows (
                  window_id String,
                  window_start DateTime64(3,'UTC'),
                  window_end DateTime64(3,'UTC'),
                  device_id LowCardinality(String),
                  interface_id String,
                  features String,
                  feature_version LowCardinality(String),
                  experiment_id String,
                  provenance LowCardinality(String),
                  mode LowCardinality(String)
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(window_start)
                ORDER BY (window_start, device_id)
                TTL toDateTime(window_start) + INTERVAL 180 DAY DELETE
                """);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.model_predictions (
                  prediction_id String,
                  model_version LowCardinality(String),
                  incident_id String,
                  window_start DateTime64(3,'UTC'),
                  window_end DateTime64(3,'UTC'),
                  predicted_class LowCardinality(String),
                  confidence Float64,
                  unknown_flag UInt8,
                  ranked_candidates String,
                  evidence String,
                  limitations String,
                  mode LowCardinality(String),
                  created_at DateTime64(3,'UTC')
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(created_at)
                ORDER BY (created_at, prediction_id)
                TTL toDateTime(created_at) + INTERVAL 365 DAY DELETE
                """);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.anomaly_scores (
                  score_id String,
                  window_start DateTime64(3,'UTC'),
                  window_end DateTime64(3,'UTC'),
                  device_id LowCardinality(String),
                  interface_id String,
                  score Float64,
                  threshold Float64,
                  is_anomaly UInt8,
                  method LowCardinality(String),
                  mode LowCardinality(String),
                  created_at DateTime64(3,'UTC')
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(created_at)
                ORDER BY (created_at, device_id)
                TTL toDateTime(created_at) + INTERVAL 180 DAY DELETE
                """);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.incident_timeline (
                  timeline_id String,
                  incident_id String,
                  event_id String,
                  observed_at DateTime64(3,'UTC'),
                  kind LowCardinality(String),
                  summary String,
                  mode LowCardinality(String),
                  created_at DateTime64(3,'UTC')
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (incident_id, observed_at)
                TTL toDateTime(observed_at) + INTERVAL 365 DAY DELETE
                """);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.experiment_observations (
                  observation_id String,
                  experiment_id String,
                  event_id String,
                  observed_at DateTime64(3,'UTC'),
                  payload String,
                  mode LowCardinality(String),
                  provenance LowCardinality(String),
                  created_at DateTime64(3,'UTC')
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (experiment_id, observed_at)
                TTL toDateTime(observed_at) + INTERVAL 365 DAY DELETE
                """);

        sql.add("""
                CREATE TABLE IF NOT EXISTS netsentinel.recovery_verifications (
                  verification_id String,
                  recovery_id String,
                  incident_id String,
                  probe_type LowCardinality(String),
                  target String,
                  success UInt8,
                  detail String,
                  observed_at DateTime64(3,'UTC'),
                  mode LowCardinality(String)
                ) ENGINE = MergeTree()
                PARTITION BY toYYYYMM(observed_at)
                ORDER BY (incident_id, observed_at)
                TTL toDateTime(observed_at) + INTERVAL 365 DAY DELETE
                """);
        return sql;
    }
}
