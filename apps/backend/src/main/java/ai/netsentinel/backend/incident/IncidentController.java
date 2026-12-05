package ai.netsentinel.backend.incident;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ai.netsentinel.backend.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1/incidents")
@Validated
public class IncidentController {

    private final IncidentService incidents;

    public IncidentController(IncidentService incidents) {
        this.incidents = incidents;
    }

    @GetMapping
    PageResponse<Map<String, Object>> list(
            @RequestParam(defaultValue = "") String status,
            @RequestParam(defaultValue = "") String severity,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        List<Map<String, Object>> items = incidents.list(status, severity, search, page, size);
        return PageResponse.of(items, incidents.count(status, severity, search), page, size);
    }

    @GetMapping("/stats")
    IncidentDtos.IncidentStats stats() {
        return incidents.stats();
    }

    @GetMapping("/{id}")
    IncidentDtos.IncidentDetail detail(@PathVariable String id) {
        return incidents.detail(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    ResponseEntity<Map<String, Object>> create(@Valid @RequestBody IncidentDtos.CreateIncidentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(incidents.create(request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    Map<String, Object> transition(@PathVariable String id,
            @Valid @RequestBody IncidentDtos.TransitionRequest request) {
        return incidents.transition(id, request);
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    ResponseEntity<Map<String, Object>> note(@PathVariable String id,
            @Valid @RequestBody IncidentDtos.NoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(incidents.addNote(id, request.body()));
    }
}
