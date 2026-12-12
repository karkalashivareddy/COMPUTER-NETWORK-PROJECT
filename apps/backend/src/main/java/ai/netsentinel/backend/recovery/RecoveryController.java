package ai.netsentinel.backend.recovery;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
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

import ai.netsentinel.backend.incident.IncidentDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1/recovery")
@Validated
public class RecoveryController {

    private final RecoveryService recovery;

    public RecoveryController(RecoveryService recovery) {
        this.recovery = recovery;
    }

    @GetMapping("/actions")
    Map<String, Object> actions() {
        return Map.of("allowedActions", recovery.allowedActions(),
                "semantics", "No executable action is registered until a scoped lab adapter and independent verification exist. "
                        + "Recovery proposals are rejected and execution remains fail-closed.");
    }

    @GetMapping
    List<Map<String, Object>> timeline(@RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return recovery.timeline(limit);
    }

    @PostMapping("/incidents/{incidentId}")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    ResponseEntity<Map<String, Object>> propose(@PathVariable String incidentId,
            @Valid @RequestBody IncidentDtos.RecoveryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(recovery.propose(incidentId, request));
    }

    @GetMapping("/{id}")
    Map<String, Object> view(@PathVariable String id) {
        return recovery.view(id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    Map<String, Object> approve(@PathVariable String id,
            @RequestBody(required = false) IncidentDtos.RecoveryDecisionRequest request) {
        return recovery.approve(id, request == null ? null : request.note());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    Map<String, Object> reject(@PathVariable String id,
            @RequestBody(required = false) IncidentDtos.RecoveryDecisionRequest request) {
        return recovery.reject(id, request == null ? null : request.note());
    }

    @PostMapping("/{id}/execute")
    @PreAuthorize("hasRole('ADMIN')")
    Map<String, Object> execute(@PathVariable String id) {
        return recovery.execute(id);
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    Map<String, Object> verify(@PathVariable String id,
            @RequestBody(required = false) IncidentDtos.VerifyRequest request) {
        return recovery.verify(id, request == null ? new IncidentDtos.VerifyRequest(null, null) : request);
    }
}
