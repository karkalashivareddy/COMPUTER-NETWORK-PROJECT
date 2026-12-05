package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.realtime.EventStreamService;

@Service
public class TelemetryService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryService.class);
    private final SyslogParser parser;
    private final TelemetryRepository repository;
    private final EventStreamService stream;

    public TelemetryService(SyslogParser parser, TelemetryRepository repository, EventStreamService stream) {
        this.parser = parser;
        this.repository = repository;
        this.stream = stream;
    }

    public TelemetryDtos.IngestResult ingest(IngestionRequest request) {
        OperatingMode mode = request.mode() == null ? OperatingMode.LIVE : request.mode();
        List<NormalizedEvent> normalized = request.events().stream()
                .map(e -> parser.parse(e, request.provenance(), mode, request.experimentId()))
                .toList();
        Set<String> requestIds = new HashSet<>();
        List<NormalizedEvent> unique = normalized.stream()
                .filter(e -> requestIds.add(e.eventId()))
                .toList();
        int withinBatchDuplicates = normalized.size() - unique.size();
        List<String> existing = repository.existingEventIds(unique.stream().map(NormalizedEvent::eventId).toList());
        List<NormalizedEvent> fresh = unique.stream()
                .filter(e -> !existing.contains(e.eventId()))
                .toList();
        repository.insertEvents(fresh);
        fresh.stream().limit(100).forEach(event -> stream.publish("telemetry.ingested", event));
        int duplicates = withinBatchDuplicates + (unique.size() - fresh.size());
        log.info("Telemetry ingest source={} accepted={} duplicates={} mode={} experiment={}",
                request.events().isEmpty() ? "-" : request.events().getFirst().sourceId(), fresh.size(), duplicates,
                mode, request.experimentId());
        return new TelemetryDtos.IngestResult(fresh.size(), duplicates, request.experimentId(), mode.name(), Instant.now(),
                duplicates > 0 ? "Duplicate event ids were suppressed; ClickHouse ReplacingMergeTree provides eventual dedupe."
                        : "Inserted as at-least-once delivery with stable event ids.");
    }

    public TelemetryDtos.ProbeResult ingestProbe(TelemetryDtos.ProbeRequest request) {
        String id = UUID.randomUUID().toString();
        Instant observedAt = request.observedAt() == null ? Instant.now() : request.observedAt();
        String mode = request.mode() == null ? "LIVE" : request.mode();
        repository.insertProbe(new TelemetryRepository.ProbeObservation(id, request.probeType(), request.sourceId(),
                request.target(), request.deviceId(), request.interfaceId(), observedAt, request.success(),
                request.latencyMs(), request.lossPct(), request.jitterMs(), request.detail(), request.experimentId(),
                request.provenance() == null ? mode : request.provenance(), mode));
        stream.publish("probe.observed", java.util.Map.of("observationId", id, "probeType", request.probeType(),
                "target", request.target(), "success", request.success(), "latencyMs", request.latencyMs(),
                "observedAt", observedAt, "mode", mode));
        return new TelemetryDtos.ProbeResult(id, mode, observedAt);
    }

    public TelemetryDtos.MeasurementResult ingestMeasurement(TelemetryDtos.MeasurementRequest request) {
        String id = UUID.randomUUID().toString();
        Instant observedAt = request.observedAt() == null ? Instant.now() : request.observedAt();
        String mode = request.mode() == null ? "LIVE" : request.mode();
        repository.insertMeasurement(id, request.deviceId(), request.interfaceId(), request.metric(),
                request.value(), request.unit(), observedAt, request.experimentId(),
                request.provenance() == null ? mode : request.provenance(), mode);
        stream.publish("measurement.observed", java.util.Map.of("measurementId", id, "metric", request.metric(),
                "value", request.value(), "unit", request.unit(), "deviceId", request.deviceId(),
                "observedAt", observedAt, "mode", mode));
        return new TelemetryDtos.MeasurementResult(id, mode, observedAt);
    }

    public List<java.util.Map<String, Object>> search(TelemetryRepository.EventFilters filters) {
        return repository.searchEvents(filters);
    }

    public List<java.util.Map<String, Object>> summary(int windowMinutes) {
        return List.of(repository.summary(windowMinutes));
    }

    public List<java.util.Map<String, Object>> metricSummary(int windowMinutes) {
        return repository.metricSummary(windowMinutes);
    }
}
