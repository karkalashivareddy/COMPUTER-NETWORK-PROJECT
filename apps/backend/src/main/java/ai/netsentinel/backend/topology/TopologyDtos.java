package ai.netsentinel.backend.topology;

import java.time.Instant;
import java.util.List;

public final class TopologyDtos {

    private TopologyDtos() {
    }

    public record TopologyResponse(Instant generatedAt, String source, String stateSemantics, String mode,
            List<DeviceNode> devices, List<LinkEdge> links, List<ServiceNode> services) {
    }

    public record DeviceNode(String id, String name, String kind, String siteId, String siteName, String managementIp,
            String expectedState, String observedState, String stateSource, String mode, double x, double y,
            long interfaceCount, long openIncidents) {
    }

    public record LinkEdge(String id, String name, String source, String target, String sourceInterface,
            String targetInterface, int capacityMbps, String expectedState, String observedState, String mode) {
    }

    public record ServiceNode(String id, String name, String kind, int port, String deviceId, boolean critical,
            String expectedState, String observedState, String mode) {
    }

    public record DeviceDetail(String id, String name, String kind, String siteId, String siteName, String managementIp,
            String vendor, String model, String expectedState, String observedState, String stateSource, String mode,
            Instant updatedAt, List<InterfaceView> interfaces, List<RouteView> routes, List<PeerView> peers,
            List<ConfigurationView> configurations, List<ServiceNode> services, List<LinkEdge> links) {
    }

    public record InterfaceView(String id, String name, String deviceId, String ipv4, int ifIndex, String adminState,
            String expectedOperState, String observedOperState, String stateSource, int speedMbps) {
    }

    public record RouteView(String id, String prefix, String nextHop, String protocol, String mode, String source) {
    }

    public record PeerView(String id, String protocol, String area, String expectedState, String observedState, String mode) {
    }

    public record ConfigurationView(String id, String version, Instant capturedAt, String content, boolean redacted,
            String sha256) {
    }

    public record PathView(String sourceId, String targetId, List<String> deviceIds, List<String> linkIds,
            int hopCount, String stateAssessment, String semantics, List<String> limitations) {
    }

    public record BlastRadius(String rootDeviceId, String semantics, List<String> affectedDevices,
            List<String> affectedServices, List<String> unaffectedDevices, int availableAlternatePaths,
            List<String> limitations) {
    }

    public record ConfigDiff(String leftId, String rightId, List<DiffLine> lines, String note) {
    }

    public record DiffLine(String kind, String text) {
    }
}
