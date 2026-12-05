package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ai.netsentinel.backend.common.PageResponse;
import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1/telemetry")
@Validated
public class TelemetryController {

    private final TelemetryService telemetry;
    private final TelemetryRepository repository;

    public TelemetryController(TelemetryService telemetry, TelemetryRepository repository) {
        this.telemetry = telemetry;
        this.repository = repository;
    }

    @PostMapping("/events")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    ResponseEntity<TelemetryDtos.IngestResult> ingest(@Valid @RequestBody IngestionRequest request) {
        return ResponseEntity.accepted().body(telemetry.ingest(request));
    }

    @GetMapping("/events")
    PageResponse<Map<String, Object>> events(
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String interfaceId,
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) EventCategory category,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant until,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) OperatingMode mode,
            @RequestParam(required = false) String experimentId,
            @RequestParam(defaultValue = "100") @Min(1) @Max(1000) int limit) {
        var filters = new TelemetryRepository.EventFilters(deviceId, interfaceId, severity, category, eventType,
                since, until, search, limit, mode, experimentId);
        List<Map<String, Object>> items = telemetry.search(filters);
        long total = repository.countEvents(filters);
        return PageResponse.of(items, total, 0, limit);
    }

    @GetMapping("/summary")
    Map<String, Object> summary(@RequestParam(defaultValue = "60") @Min(1) @Max(1440) int windowMinutes) {
        Map<String, Object> source = new java.util.LinkedHashMap<>(telemetry.summary(windowMinutes).getFirst());
        source.put("generatedAt", Instant.now());
        source.put("operatingMode", "REPLAY/SIMULATED depending on stored observation mode");
        return source;
    }

    @GetMapping("/rate")
    List<Map<String, Object>> rate(@RequestParam(defaultValue = "120") @Min(1) @Max(10080) int windowMinutes) {
        return repository.eventRate(windowMinutes);
    }

    @PostMapping("/probes")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    ResponseEntity<TelemetryDtos.ProbeResult> probe(@Valid @RequestBody TelemetryDtos.ProbeRequest request) {
        return ResponseEntity.accepted().body(telemetry.ingestProbe(request));
    }

    @GetMapping("/probes")
    List<Map<String, Object>> probes(@RequestParam(required = false) String target,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
        return repository.latestProbes(target, limit);
    }

    @PostMapping("/measurements")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    ResponseEntity<TelemetryDtos.MeasurementResult> measurement(
            @Valid @RequestBody TelemetryDtos.MeasurementRequest request) {
        return ResponseEntity.accepted().body(telemetry.ingestMeasurement(request));
    }

    @GetMapping("/metrics")
    List<Map<String, Object>> metrics(@RequestParam(defaultValue = "120") @Min(1) @Max(10080) int windowMinutes) {
        return telemetry.metricSummary(windowMinutes);
    }

    @GetMapping("/metrics/{metric}/series")
    List<Map<String, Object>> series(@PathVariable String metric,
            @RequestParam(defaultValue = "120") @Min(1) @Max(10080) int windowMinutes) {
        return repository.metricSeries(metric, windowMinutes);
    }

    @GetMapping("/predictions")
    List<Map<String, Object>> predictions(@RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit) {
        return repository.recentPredictions(limit);
    }
}
