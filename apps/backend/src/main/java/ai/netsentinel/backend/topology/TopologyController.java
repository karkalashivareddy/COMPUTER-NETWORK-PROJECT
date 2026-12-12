package ai.netsentinel.backend.topology;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ai.netsentinel.backend.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1")
@Validated
public class TopologyController {

    private final TopologyRepository topology;
    private final ConfigDiffService configDiff;

    public TopologyController(TopologyRepository topology, ConfigDiffService configDiff) {
        this.topology = topology;
        this.configDiff = configDiff;
    }

    @GetMapping("/topology")
    TopologyDtos.TopologyResponse topology() {
        return topology.topology();
    }

    @GetMapping("/topology/state")
    Map<String, Object> state() {
        TopologyDtos.TopologyResponse t = topology.topology();
        long up = t.devices().stream().filter(d -> "UP".equals(d.observedState())).count();
        long down = t.devices().stream().filter(d -> "DOWN".equals(d.observedState())).count();
        long unknown = t.devices().stream().filter(d -> "UNKNOWN".equals(d.observedState())).count();
        return Map.of("generatedAt", Instant.now(), "expectedDevices", t.devices().size(),
                "observedUp", up, "observedDown", down, "observedUnknown", unknown,
                "sourceMode", t.mode(), "semantics",
                "EXPECTED comes from declared lab design. OBSERVED unknown means no live telemetry has verified the device.",
                "links", t.links().size(), "services", t.services().size());
    }

    @GetMapping("/topology/paths")
    List<TopologyDtos.PathView> paths(@RequestParam String sourceId, @RequestParam String targetId,
            @RequestParam(defaultValue = "5") @Min(1) @Max(10) int maxPaths) {
        return topology.paths(sourceId, targetId, maxPaths);
    }

    @GetMapping("/topology/blast-radius/{deviceId}")
    TopologyDtos.BlastRadius blastRadius(@PathVariable String deviceId) {
        return topology.blastRadius(deviceId);
    }

    @GetMapping("/topology/snapshots")
    List<Map<String, Object>> snapshots() {
        return topology.snapshots();
    }

    @GetMapping("/services")
    List<TopologyDtos.ServiceNode> services() {
        return topology.services();
    }

    @GetMapping("/devices")
    PageResponse<TopologyDtos.DeviceNode> devices(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "") String kind,
            @RequestParam(defaultValue = "") String siteId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return PageResponse.of(topology.devices(search, kind, siteId, page, size),
                topology.countDevices(search, kind, siteId), page, size);
    }

    @GetMapping("/devices/options")
    List<Map<String, Object>> deviceOptions() {
        return topology.allDeviceOptions();
    }

    @GetMapping("/devices/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    ResponseEntity<Map<String, Object>> device(@PathVariable String id) {
        return topology.device(id).map(device -> ResponseEntity.ok(Map.of(
                "device", device,
                "incidents", topology.incidentLinks(id),
                "source", "NEO4J",
                "warnings", List.of("Observed state may be UNKNOWN; do not infer live health from declared topology."))))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/devices/{id}/configurations")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    List<TopologyDtos.ConfigurationView> configurations(@PathVariable String id) {
        return topology.configurations(id);
    }

    @GetMapping("/devices/{id}/path")
    List<TopologyDtos.PathView> pathsFrom(@PathVariable String id, @RequestParam String targetId,
            @RequestParam(defaultValue = "5") @Min(1) @Max(10) int maxPaths) {
        return topology.paths(id, targetId, maxPaths);
    }

    @GetMapping("/configurations/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    ResponseEntity<TopologyDtos.ConfigurationView> configuration(@PathVariable String id) {
        return topology.configuration(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/configurations/{id}/diff")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    TopologyDtos.ConfigDiff diff(@PathVariable String id, @RequestParam String againstId) {
        return configDiff.diff(id, againstId);
    }
}
