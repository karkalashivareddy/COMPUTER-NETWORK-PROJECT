package ai.netsentinel.backend.telemetry;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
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
    private static final long MAX_EVENT_OFFSET = 1_000_000L;

    private final TelemetryService telemetry;
    private final TelemetryRepository repository;

    public TelemetryController(TelemetryService telemetry, TelemetryRepository repository) {
        this.telemetry = telemetry;
        this.repository = repository;
    }

    @PostMapping("/events")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    ResponseEntity<TelemetryDtos.IngestResult> ingest(@Valid @RequestBody IngestionRequest request,
            Authentication authentication) {
        request.validateAttributes();
        return ResponseEntity.accepted().body(telemetry.ingest(request, authentication.getName()));
    }

    @GetMapping("/events")
    PageResponse<Map<String, Object>> events(
            @RequestParam(required = false) @jakarta.validation.constraints.Size(max = 120) String deviceId,
            @RequestParam(required = false) @jakarta.validation.constraints.Size(max = 160) String interfaceId,
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) EventCategory category,
            @RequestParam(required = false) @jakarta.validation.constraints.Size(max = 80) String eventType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant until,
            @RequestParam(required = false) @jakarta.validation.constraints.Size(max = 120) String search,
            @RequestParam(required = false) OperatingMode mode,
            @RequestParam(required = false) @jakarta.validation.constraints.Size(max = 80) String experimentId,
            @RequestParam(defaultValue = "100") @Min(1) @Max(1000) int limit,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page) {
        validateEventQuery(deviceId, interfaceId, since, until, search, limit, page);
        var filters = new TelemetryRepository.EventFilters(deviceId, interfaceId, severity, category, eventType,
                since, until, search, limit, mode, experimentId, page);
        List<Map<String, Object>> items = telemetry.search(filters);
        long total = repository.countEvents(filters);
        return PageResponse.of(items, total, page, limit);
    }

    private static void validateEventQuery(String deviceId, String interfaceId, Instant since, Instant until,
            String search, int limit, int page) {
        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException("limit must be between 1 and 1000.");
        }
        if (page < 0 || page > 100_000) {
            throw new IllegalArgumentException("page must be between 0 and 100000.");
        }
        if ((long) page * limit > MAX_EVENT_OFFSET) {
            throw new IllegalArgumentException("The requested telemetry page is too deep; refine the filters.");
        }
        if (deviceId != null && deviceId.length() > 120) {
            throw new IllegalArgumentException("deviceId must be at most 120 characters.");
        }
        if (interfaceId != null && interfaceId.length() > 160) {
            throw new IllegalArgumentException("interfaceId must be at most 160 characters.");
        }
        if (search != null && search.length() > 120) {
            throw new IllegalArgumentException("search must be at most 120 characters.");
        }
        if (since != null && until != null) {
            if (since.isAfter(until)) {
                throw new IllegalArgumentException("since must be less than or equal to until.");
            }
            if (Duration.between(since, until).compareTo(Duration.ofDays(90)) > 0) {
                throw new IllegalArgumentException("The telemetry event time range cannot exceed 90 days.");
            }
        }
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
    ResponseEntity<TelemetryDtos.ProbeResult> probe(@Valid @RequestBody TelemetryDtos.ProbeRequest request,
            Authentication authentication) {
        return ResponseEntity.accepted().body(telemetry.ingestProbe(request, authentication.getName()));
    }

    @GetMapping("/probes")
    List<Map<String, Object>> probes(@RequestParam(required = false) String target,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
        return repository.latestProbes(target, limit);
    }

    @PostMapping("/measurements")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    ResponseEntity<TelemetryDtos.MeasurementResult> measurement(
            @Valid @RequestBody TelemetryDtos.MeasurementRequest request, Authentication authentication) {
        return ResponseEntity.accepted().body(telemetry.ingestMeasurement(request, authentication.getName()));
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
