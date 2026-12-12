package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import ai.netsentinel.backend.common.Exceptions.DependencyUnavailableException;
import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.Severity;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TelemetryRepository {

    private final JdbcTemplate jdbc;
    private final SyslogParser parser;
    private final ai.netsentinel.backend.config.AppProperties properties;

    public TelemetryRepository(@Qualifier("clickHouseJdbcTemplate") JdbcTemplate jdbc, SyslogParser parser,
            ai.netsentinel.backend.config.AppProperties properties) {
        this.jdbc = jdbc;
        this.parser = parser;
        this.properties = properties;
    }

    public boolean ping() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return true;
        } catch (DataAccessException ex) {
            return false;
        }
    }

    public List<String> existingEventIds(List<String> eventIds) {
        if (eventIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(eventIds.size(), "?"));
        try {
            return jdbc.query("SELECT event_id FROM netsentinel.normalized_events FINAL WHERE event_id IN (" + placeholders + ")",
                    (rs, rowNum) -> rs.getString(1), eventIds.toArray());
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public void insertEvents(List<NormalizedEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        try {
            jdbc.batchUpdate("""
                    INSERT INTO netsentinel.raw_logs
                    (event_id, source_id, device_id, observed_at, ingested_at, facility, severity, raw_message,
                     schema_version, provenance, mode, redaction_applied, ingest_id)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, events, 100, (ps, e) -> {
                ps.setString(1, e.eventId());
                ps.setString(2, e.sourceId());
                ps.setString(3, e.deviceId());
                ps.setTimestamp(4, java.sql.Timestamp.from(e.observedAt()));
                ps.setTimestamp(5, java.sql.Timestamp.from(e.ingestedAt()));
                ps.setString(6, e.facility() == null ? "" : e.facility());
                ps.setString(7, e.severity().name());
                ps.setString(8, e.rawMessage() == null ? "" : e.rawMessage());
                ps.setInt(9, e.schemaVersion());
                ps.setString(10, e.provenance());
                ps.setString(11, e.mode().name());
                ps.setInt(12, e.redactionApplied() ? 1 : 0);
                ps.setString(13, e.eventId());
            });
            jdbc.batchUpdate("""
                    INSERT INTO netsentinel.normalized_events
                    (event_id, source_id, device_id, interface_id, observed_at, ingested_at, category, protocol,
                     severity, event_type, message, template_id, attributes, schema_version, correlation_id,
                     experiment_id, provenance, mode, raw_ref)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, events, 100, (ps, e) -> {
                ps.setString(1, e.eventId());
                ps.setString(2, e.sourceId());
                ps.setString(3, e.deviceId());
                ps.setString(4, e.interfaceId());
                ps.setTimestamp(5, java.sql.Timestamp.from(e.observedAt()));
                ps.setTimestamp(6, java.sql.Timestamp.from(e.ingestedAt()));
                ps.setString(7, e.category().name());
                ps.setString(8, e.protocol());
                ps.setString(9, e.severity().name());
                ps.setString(10, e.eventType());
                ps.setString(11, e.message());
                ps.setString(12, e.templateId());
                ps.setString(13, parser.attributesJson(e.attributes()));
                ps.setInt(14, e.schemaVersion());
                ps.setString(15, e.correlationId());
                ps.setString(16, e.experimentId());
                ps.setString(17, e.provenance());
                ps.setString(18, e.mode().name());
                ps.setString(19, e.rawRef());
            });
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> searchEvents(EventFilters filters) {
        StringBuilder sql = new StringBuilder("""
                SELECT event_id, source_id, device_id, interface_id, observed_at, ingested_at, category, protocol,
                       severity, event_type, message, template_id, attributes, schema_version, correlation_id,
                       experiment_id, provenance, mode, raw_ref
                FROM netsentinel.normalized_events FINAL WHERE 1=1
                """);
        List<Object> params = new java.util.ArrayList<>();
        appendFilters(sql, params, filters);
        sql.append(" ORDER BY observed_at DESC, event_id DESC LIMIT ? OFFSET ?");
        int limit = Math.min(Math.min(Math.max(filters.limit(), 1), 1000), properties.queryMaxRows());
        long offset = (long) Math.max(filters.page(), 0) * limit;
        params.add(limit);
        params.add(offset);
        try {
            return jdbc.query(sql.toString(), (rs, rowNum) -> {
                Map<String, Object> row = new java.util.LinkedHashMap<>();
                row.put("eventId", rs.getString("event_id"));
                row.put("sourceId", rs.getString("source_id"));
                row.put("deviceId", rs.getString("device_id"));
                row.put("interfaceId", rs.getString("interface_id"));
                row.put("observedAt", toInstant(rs.getObject("observed_at")));
                row.put("ingestedAt", toInstant(rs.getObject("ingested_at")));
                row.put("category", rs.getString("category"));
                row.put("protocol", rs.getString("protocol"));
                row.put("severity", rs.getString("severity"));
                row.put("eventType", rs.getString("event_type"));
                row.put("message", rs.getString("message"));
                row.put("templateId", rs.getString("template_id"));
                row.put("attributes", rs.getString("attributes"));
                row.put("schemaVersion", rs.getInt("schema_version"));
                row.put("correlationId", rs.getString("correlation_id"));
                row.put("experimentId", rs.getString("experiment_id"));
                row.put("provenance", rs.getString("provenance"));
                row.put("mode", rs.getString("mode"));
                row.put("rawRef", rs.getString("raw_ref"));
                return row;
            }, params.toArray());
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public long countEvents(EventFilters filters) {
        StringBuilder sql = new StringBuilder("SELECT count() FROM netsentinel.normalized_events FINAL WHERE 1=1");
        List<Object> params = new java.util.ArrayList<>();
        appendFilters(sql, params, filters);
        try {
            Long value = jdbc.queryForObject(sql.toString(), Long.class, params.toArray());
            return value == null ? 0 : value;
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public Map<String, Object> summary(int windowMinutes) {
        int window = Math.max(1, Math.min(1440, windowMinutes));
        try {
            Map<String, Object> row = jdbc.queryForMap("""
                    SELECT count() AS total,
                           countIf(severity IN ('ERROR','CRITICAL')) AS errors,
                           countIf(event_type = 'LINK_DOWN') AS linkDown,
                           countIf(event_type = 'DNS_RESOLUTION_FAILED') AS dnsFailures,
                           uniqExact(device_id) AS affectedDevices,
                           max(observed_at) AS latestObservation,
                           groupUniqArray(6)(mode) AS modes
                    FROM netsentinel.normalized_events FINAL
                    WHERE observed_at >= now64(3) - INTERVAL ? MINUTE
                    """, window);
            Map<String, Object> result = new java.util.LinkedHashMap<>(row);
            result.put("latestObservation", toInstant(row.get("latestObservation")));
            result.put("modes", stringList(row.get("modes")));
            result.put("windowMinutes", window);
            result.put("source", "CLICKHOUSE.normalized_events");
            return result;
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    private static List<String> stringList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof java.sql.Array sqlArray) {
            try {
                Object array = sqlArray.getArray();
                if (array instanceof Object[] objects) {
                    return java.util.Arrays.stream(objects).map(String::valueOf).toList();
                }
            } catch (java.sql.SQLException ignored) {
                return List.of();
            }
        }
        if (value instanceof Object[] objects) {
            return java.util.Arrays.stream(objects).map(String::valueOf).toList();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of(String.valueOf(value));
    }

    public List<Map<String, Object>> eventRate(int windowMinutes) {
        int window = Math.max(1, Math.min(10080, windowMinutes));
        try {
            return jdbc.query("""
                    SELECT toStartOfMinute(observed_at) AS bucket,
                           count() AS total,
                           countIf(severity IN ('ERROR','CRITICAL')) AS errors
                    FROM netsentinel.normalized_events FINAL
                    WHERE observed_at >= now64(3) - INTERVAL ? MINUTE
                    GROUP BY bucket ORDER BY bucket
                    """, (rs, rowNum) -> Map.of(
                    "bucket", toInstant(rs.getObject("bucket")),
                    "total", rs.getLong("total"),
                    "errors", rs.getLong("errors")), window);
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public void insertProbe(ProbeObservation probe) {
        try {
            jdbc.update("""
                    INSERT INTO netsentinel.probe_observations
                    (observation_id, probe_type, source_id, target, device_id, interface_id, observed_at, ingested_at,
                     success, latency_ms, loss_pct, jitter_ms, detail, experiment_id, provenance, mode)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, probe.observationId(), probe.probeType(), probe.sourceId(), probe.target(),
                    nullToEmpty(probe.deviceId()), nullToEmpty(probe.interfaceId()),
                    java.sql.Timestamp.from(probe.observedAt()), java.sql.Timestamp.from(Instant.now()),
                    probe.success() ? 1 : 0, probe.latencyMs(), probe.lossPct(), probe.jitterMs(),
                    probe.detail() == null ? "" : probe.detail(), nullToEmpty(probe.experimentId()),
                    probe.provenance(), probe.mode());
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> latestProbes(String target, int limit) {
        try {
            return jdbc.query("""
                    SELECT * FROM netsentinel.probe_observations
                    WHERE (? = '' OR target = ?)
                    ORDER BY observed_at DESC LIMIT ?
                    """, (rs, rowNum) -> Map.of(
                    "observationId", rs.getString("observation_id"),
                    "probeType", rs.getString("probe_type"),
                    "target", rs.getString("target"),
                    "success", rs.getInt("success") == 1,
                    "latencyMs", rs.getDouble("latency_ms"),
                    "lossPct", rs.getDouble("loss_pct"),
                    "jitterMs", rs.getDouble("jitter_ms"),
                    "observedAt", toInstant(rs.getObject("observed_at")),
                    "mode", rs.getString("mode"),
                    "provenance", rs.getString("provenance")),
                    target == null ? "" : target, target == null ? "" : target, Math.min(500, Math.max(1, limit)));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public void insertMeasurement(String id, String sourceId, String deviceId, String interfaceId, String metric, double value,
            String unit, Instant observedAt, String experimentId, String provenance, String mode) {
        try {
            jdbc.update("""
                    INSERT INTO netsentinel.measurements
                    (measurement_id, source_id, device_id, interface_id, metric, value, unit, observed_at, ingested_at,
                     experiment_id, provenance, mode)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                    """, id, sourceId, nullToEmpty(deviceId), nullToEmpty(interfaceId), metric, value, unit,
                    java.sql.Timestamp.from(observedAt), java.sql.Timestamp.from(Instant.now()),
                    nullToEmpty(experimentId), provenance, mode);
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> metricSeries(String metric, int windowMinutes) {
        try {
            return jdbc.query("""
                    SELECT toStartOfMinute(observed_at) AS bucket, avg(value) AS value, max(value) AS maxValue,
                           count() AS samples
                    FROM netsentinel.measurements
                    WHERE metric = ? AND observed_at >= now64(3) - INTERVAL ? MINUTE
                    GROUP BY bucket ORDER BY bucket
                    """, (rs, rowNum) -> Map.of(
                    "bucket", toInstant(rs.getObject("bucket")),
                    "value", rs.getDouble("value"),
                    "maxValue", rs.getDouble("maxValue"),
                    "samples", rs.getLong("samples")), metric, Math.min(10080, Math.max(1, windowMinutes)));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> metricSummary(int windowMinutes) {
        try {
            return jdbc.query("""
                    SELECT metric, avg(value) AS avgValue, max(value) AS maxValue, count() AS samples,
                           max(observed_at) AS latest, any(mode) AS mode
                    FROM netsentinel.measurements
                    WHERE observed_at >= now64(3) - INTERVAL ? MINUTE
                    GROUP BY metric ORDER BY metric
                    """, (rs, rowNum) -> Map.of(
                    "metric", rs.getString("metric"),
                    "average", rs.getDouble("avgValue"),
                    "maximum", rs.getDouble("maxValue"),
                    "samples", rs.getLong("samples"),
                    "latest", toInstant(rs.getObject("latest")),
                    "mode", rs.getString("mode")), Math.min(10080, Math.max(1, windowMinutes)));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public void insertPrediction(String id, String modelVersion, String incidentId, Instant windowStart,
            Instant windowEnd, String predictedClass, double confidence, boolean unknown, String ranked,
            String evidence, String limitations, String mode) {
        try {
            jdbc.update("""
                    INSERT INTO netsentinel.model_predictions
                    (prediction_id, model_version, incident_id, window_start, window_end, predicted_class, confidence,
                     unknown_flag, ranked_candidates, evidence, limitations, mode, created_at)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, id, modelVersion, nullToEmpty(incidentId), java.sql.Timestamp.from(windowStart),
                    java.sql.Timestamp.from(windowEnd), predictedClass, confidence, unknown ? 1 : 0, ranked, evidence,
                    limitations, mode, java.sql.Timestamp.from(Instant.now()));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> recentPredictions(int limit) {
        try {
            return jdbc.query("""
                    SELECT * FROM netsentinel.model_predictions ORDER BY created_at DESC LIMIT ?
                    """, (rs, rowNum) -> Map.of(
                    "predictionId", rs.getString("prediction_id"),
                    "modelVersion", rs.getString("model_version"),
                    "predictedClass", rs.getString("predicted_class"),
                    "confidence", rs.getDouble("confidence"),
                    "unknown", rs.getInt("unknown_flag") == 1,
                    "createdAt", toInstant(rs.getObject("created_at")),
                    "mode", rs.getString("mode")), Math.min(500, Math.max(1, limit)));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public void insertIncidentTimeline(String id, String incidentId, String eventId, Instant observedAt, String kind,
            String summary, String mode) {
        try {
            jdbc.update("""
                    INSERT INTO netsentinel.incident_timeline
                    (timeline_id, incident_id, event_id, observed_at, kind, summary, mode, created_at)
                    VALUES (?,?,?,?,?,?,?,?)
                    """, id, incidentId, nullToEmpty(eventId), java.sql.Timestamp.from(observedAt), kind,
                    summary == null ? "" : summary, mode, java.sql.Timestamp.from(Instant.now()));
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> incidentTimeline(String incidentId) {
        try {
            return jdbc.query("""
                    SELECT * FROM netsentinel.incident_timeline WHERE incident_id = ? ORDER BY observed_at
                    """, (rs, rowNum) -> Map.of(
                    "timelineId", rs.getString("timeline_id"),
                    "eventId", rs.getString("event_id"),
                    "observedAt", toInstant(rs.getObject("observed_at")),
                    "kind", rs.getString("kind"),
                    "summary", rs.getString("summary"),
                    "mode", rs.getString("mode")), incidentId);
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> eventBucketsForReplay(String experimentId) {
        try {
            return jdbc.query("""
                    SELECT event_id, observed_at, event_type, severity, device_id, message
                    FROM netsentinel.normalized_events FINAL
                    WHERE experiment_id = ?
                    ORDER BY observed_at ASC LIMIT 5000
                    """, (rs, rowNum) -> Map.of(
                    "eventId", rs.getString("event_id"),
                    "observedAt", toInstant(rs.getObject("observed_at")),
                    "eventType", rs.getString("event_type"),
                    "severity", rs.getString("severity"),
                    "deviceId", rs.getString("device_id"),
                    "message", rs.getString("message")), experimentId);
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    public List<Map<String, Object>> experiments() {
        try {
            return jdbc.query("""
                    SELECT experiment_id, groupUniqArray(mode) AS modes, count() AS events,
                           min(observed_at) AS firstObservation, max(observed_at) AS lastObservation
                    FROM netsentinel.normalized_events FINAL
                    WHERE experiment_id != ''
                    GROUP BY experiment_id ORDER BY lastObservation DESC LIMIT 100
                    """, (rs, rowNum) -> {
                        List<String> modes = stringList(rs.getObject("modes"));
                        Map<String, Object> row = new java.util.LinkedHashMap<>();
                        row.put("experimentId", rs.getString("experiment_id"));
                        row.put("modes", modes);
                        row.put("events", rs.getLong("events"));
                        row.put("firstObservation", toInstant(rs.getObject("firstObservation")));
                        row.put("lastObservation", toInstant(rs.getObject("lastObservation")));
                        return row;
                    });
        } catch (DataAccessException ex) {
            throw unavailable(ex);
        }
    }

    private void appendFilters(StringBuilder sql, List<Object> params, EventFilters filters) {
        if (filters.deviceId() != null && !filters.deviceId().isBlank()) {
            sql.append(" AND device_id = ?");
            params.add(filters.deviceId());
        }
        if (filters.interfaceId() != null && !filters.interfaceId().isBlank()) {
            sql.append(" AND interface_id = ?");
            params.add(filters.interfaceId());
        }
        if (filters.severity() != null) {
            sql.append(" AND severity = ?");
            params.add(filters.severity().name());
        }
        if (filters.category() != null) {
            sql.append(" AND category = ?");
            params.add(filters.category().name());
        }
        if (filters.eventType() != null && !filters.eventType().isBlank()) {
            sql.append(" AND event_type = ?");
            params.add(filters.eventType());
        }
        if (filters.since() != null) {
            sql.append(" AND observed_at >= ?");
            params.add(java.sql.Timestamp.from(filters.since()));
        }
        if (filters.until() != null) {
            sql.append(" AND observed_at <= ?");
            params.add(java.sql.Timestamp.from(filters.until()));
        }
        if (filters.search() != null && !filters.search().isBlank()) {
            sql.append(" AND positionCaseInsensitive(message, ?) > 0");
            params.add(filters.search().substring(0, Math.min(120, filters.search().length())));
        }
        if (filters.mode() != null) {
            sql.append(" AND mode = ?");
            params.add(filters.mode().name());
        }
        if (filters.experimentId() != null && !filters.experimentId().isBlank()) {
            sql.append(" AND experiment_id = ?");
            params.add(filters.experimentId());
        }
    }

    private static Instant toInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof java.time.LocalDateTime localDateTime) {
            return localDateTime.toInstant(java.time.ZoneOffset.UTC);
        }
        if (value instanceof java.time.OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        if (value instanceof java.util.Date date) {
            return date.toInstant();
        }
        return Instant.parse(value.toString().replace(' ', 'T') + (value.toString().contains("Z") ? "" : "Z"));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private DependencyUnavailableException unavailable(DataAccessException ex) {
        return new DependencyUnavailableException("CLICKHOUSE",
                "ClickHouse is unavailable or the telemetry schema is not ready.", ex);
    }

    public record EventFilters(String deviceId, String interfaceId, Severity severity, EventCategory category,
            String eventType, Instant since, Instant until, String search, int limit,
            ai.netsentinel.backend.domain.OperatingMode mode, String experimentId, int page) {
    }

    public record ProbeObservation(String observationId, String probeType, String sourceId, String target,
            String deviceId, String interfaceId, Instant observedAt, boolean success, double latencyMs,
            double lossPct, double jitterMs, String detail, String experimentId, String provenance, String mode) {
    }
}
