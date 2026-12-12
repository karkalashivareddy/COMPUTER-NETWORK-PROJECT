package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.common.Exceptions.ForbiddenOperationException;

@Service
public class TelemetryService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryService.class);
    private static final String AUTHENTICATED_API_PROVENANCE = "AUTHENTICATED_SESSION_API";
    private static final String UNVERIFIED_RUN_NOTE = "Source identity and provenance were derived from the authenticated session; "
            + "caller values were ignored. No experiment id was attached because this build has no server-verified "
            + "experiment/run registry.";
    private final SyslogParser parser;
    private final TelemetryRepository repository;
    private final EventStreamService stream;

    public TelemetryService(SyslogParser parser, TelemetryRepository repository, EventStreamService stream) {
        this.parser = parser;
        this.repository = repository;
        this.stream = stream;
    }

    public TelemetryDtos.IngestResult ingest(IngestionRequest request, String authenticatedActor) {
        String sourceId = authenticatedSourceId(authenticatedActor);
        OperatingMode mode = acceptedMode(request.mode());
        List<NormalizedEvent> normalized = request.events().stream()
                .map(e -> parser.parse(withSourceId(e, sourceId), AUTHENTICATED_API_PROVENANCE, mode, ""))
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
        fresh.stream().limit(100).forEach(event -> stream.publish("telemetry.event", Map.of(
                "eventId", event.eventId(),
                "observedAt", event.observedAt(),
                "category", event.category().name(),
                "severity", event.severity().name(),
                "mode", event.mode().name(),
                "refetchRequired", true)));
        int duplicates = withinBatchDuplicates + (unique.size() - fresh.size());
        log.info("Telemetry ingest accepted={} duplicates={} mode={} experimentAssociation=none",
                fresh.size(), duplicates, mode);
        return new TelemetryDtos.IngestResult(fresh.size(), duplicates, null, mode.name(), Instant.now(),
                (duplicates > 0
                        ? "Duplicate event ids were suppressed; ClickHouse ReplacingMergeTree provides eventual dedupe. "
                        : "Inserted as at-least-once delivery with stable event ids. ")
                        + UNVERIFIED_RUN_NOTE);
    }

    public TelemetryDtos.ProbeResult ingestProbe(TelemetryDtos.ProbeRequest request, String authenticatedActor) {
        String sourceId = authenticatedSourceId(authenticatedActor);
        OperatingMode mode = acceptedMode(request.mode());
        String id = UUID.randomUUID().toString();
        Instant observedAt = request.observedAt() == null ? Instant.now() : request.observedAt();
        repository.insertProbe(new TelemetryRepository.ProbeObservation(id, request.probeType(), sourceId,
                request.target(), request.deviceId(), request.interfaceId(), observedAt, request.success(),
                request.latencyMs(), request.lossPct(), request.jitterMs(), request.detail(), "",
                AUTHENTICATED_API_PROVENANCE, mode.name()));
        stream.publish("probe.observed", java.util.Map.of("observationId", id, "probeType", request.probeType(),
                "target", request.target(), "success", request.success(), "latencyMs", request.latencyMs(),
                "observedAt", observedAt, "mode", mode.name()));
        return new TelemetryDtos.ProbeResult(id, mode.name(), observedAt, UNVERIFIED_RUN_NOTE);
    }

    public TelemetryDtos.MeasurementResult ingestMeasurement(TelemetryDtos.MeasurementRequest request,
            String authenticatedActor) {
        String sourceId = authenticatedSourceId(authenticatedActor);
        OperatingMode mode = acceptedMode(request.mode());
        String id = UUID.randomUUID().toString();
        Instant observedAt = request.observedAt() == null ? Instant.now() : request.observedAt();
        repository.insertMeasurement(id, sourceId, request.deviceId(), request.interfaceId(), request.metric(),
                request.value(), request.unit(), observedAt, "", AUTHENTICATED_API_PROVENANCE, mode.name());
        stream.publish("measurement.observed", java.util.Map.of("measurementId", id, "metric", request.metric(),
                "value", request.value(), "unit", request.unit(), "deviceId", request.deviceId(),
                "observedAt", observedAt, "mode", mode.name()));
        return new TelemetryDtos.MeasurementResult(id, mode.name(), observedAt, UNVERIFIED_RUN_NOTE);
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

    private static String authenticatedSourceId(String actor) {
        if (actor == null || actor.isBlank()) {
            throw new ForbiddenOperationException("Telemetry ingestion requires an authenticated source identity.");
        }
        return "user:" + actor.trim();
    }

    private static OperatingMode acceptedMode(OperatingMode requested) {
        if (requested == null) {
            throw new IllegalArgumentException("Telemetry ingestion requires an explicit REPLAY or SIMULATED mode.");
        }
        if (requested != OperatingMode.REPLAY && requested != OperatingMode.SIMULATED) {
            throw new IllegalArgumentException("Telemetry API ingestion accepts REPLAY or SIMULATED only; LIVE requires a verified collector.");
        }
        return requested;
    }

    private static IngestionRequest.EventInput withSourceId(IngestionRequest.EventInput input, String sourceId) {
        return new IngestionRequest.EventInput(input.eventId(), sourceId, input.deviceId(), input.interfaceId(),
                input.rawMessage(), input.observedAt(), input.category(), input.protocol(), input.severity(),
                input.eventType(), input.message(), input.correlationId(), input.attributes(), input.facility(),
                input.priority());
    }
}
