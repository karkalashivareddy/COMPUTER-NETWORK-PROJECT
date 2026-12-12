package ai.netsentinel.backend.topology;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.neo4j.driver.types.Node;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Repository;

@Repository
public class TopologyRepository {

    private final Neo4jClient neo4j;

    public TopologyRepository(Neo4jClient neo4j) {
        this.neo4j = neo4j;
    }

    public TopologyDtos.TopologyResponse topology() {
        List<TopologyDtos.DeviceNode> devices = neo4j.query("""
                MATCH (d:Device)
                OPTIONAL MATCH (d)-[:LOCATED_IN]->(s:Site)
                OPTIONAL MATCH (d)-[:HAS_INTERFACE]->(i:Interface)
                OPTIONAL MATCH (inc:Incident)-[:AFFECTS]->(d)
                  WHERE inc.status <> 'RESOLVED'
                RETURN d, s, count(DISTINCT i) AS interfaceCount, count(DISTINCT inc) AS openIncidents
                ORDER BY d.name
                """).fetch().all().stream()
                .map(row -> {
                    Node d = (Node) row.get("d");
                    Node site = row.get("s") == null ? null : (Node) row.get("s");
                    return new TopologyDtos.DeviceNode(
                            text(d, "id"), text(d, "name"), text(d, "kind"),
                            text(d, "siteId"), site == null ? "" : text(site, "name"),
                            text(d, "managementIp"), text(d, "expectedState"), text(d, "observedState"),
                            text(d, "stateSource"), text(d, "mode"), number(d, "x"), number(d, "y"),
                            ((Number) row.get("interfaceCount")).longValue(),
                            ((Number) row.get("openIncidents")).longValue());
                }).toList();

        List<TopologyDtos.LinkEdge> links = neo4j.query("""
                MATCH (l:Link)-[:HAS_ENDPOINT]->(i:Interface)<-[:HAS_INTERFACE]-(d:Device)
                WITH l, collect(i) AS interfaces, collect(d) AS devices
                WHERE size(interfaces) >= 2
                RETURN l, interfaces[0] AS a, interfaces[1] AS b, devices[0] AS da, devices[1] AS db
                ORDER BY l.id
                """).fetch().all().stream()
                .map(row -> {
                    Node l = (Node) row.get("l");
                    Node a = (Node) row.get("a");
                    Node b = (Node) row.get("b");
                    Node da = (Node) row.get("da");
                    Node db = (Node) row.get("db");
                    return new TopologyDtos.LinkEdge(text(l, "id"), text(l, "name"), text(da, "id"), text(db, "id"),
                            text(a, "id"), text(b, "id"), integer(l, "capacityMbps"), text(l, "expectedState"),
                            text(l, "observedState"), text(l, "mode"));
                }).toList();

        List<TopologyDtos.ServiceNode> services = services();
        return new TopologyDtos.TopologyResponse(Instant.now(), "NEO4J.declared_topology",
                "EXPECTED state is the declared lab design. OBSERVED state is UNKNOWN until real probe/interface telemetry is ingested.",
                "SIMULATED/OFFLINE", devices, links, services);
    }

    public List<TopologyDtos.ServiceNode> services() {
        return neo4j.query("""
                MATCH (s:Service)
                RETURN s ORDER BY s.name
                """).fetch().all().stream().map(row -> {
                    Node s = (Node) row.get("s");
                    return new TopologyDtos.ServiceNode(text(s, "id"), text(s, "name"), text(s, "kind"),
                            integer(s, "port"), text(s, "deviceId"), bool(s, "critical"), text(s, "expectedState"),
                            text(s, "observedState"), text(s, "mode"));
                }).toList();
    }

    public List<TopologyDtos.DeviceNode> devices(String search, String kind, String siteId, int page, int size) {
        Map<String, Object> params = Map.of("search", nullToEmpty(search), "kind", nullToEmpty(kind),
                "siteId", nullToEmpty(siteId), "skip", (long) page * size, "limit", size);
        return neo4j.query("""
                MATCH (d:Device) OPTIONAL MATCH (d)-[:LOCATED_IN]->(s:Site)
                OPTIONAL MATCH (d)-[:HAS_INTERFACE]->(i:Interface)
                OPTIONAL MATCH (inc:Incident)-[:AFFECTS]->(d)
                WITH d, s, i, inc
                WHERE (inc IS NULL OR inc.status <> 'RESOLVED')
                  AND ($search = '' OR toLower(d.name) CONTAINS toLower($search) OR d.managementIp CONTAINS $search)
                  AND ($kind = '' OR d.kind = $kind)
                  AND ($siteId = '' OR d.siteId = $siteId)
                RETURN d, s, count(DISTINCT i) AS interfaceCount, count(DISTINCT inc) AS openIncidents
                ORDER BY d.name SKIP $skip LIMIT $limit
                """).bindAll(params).fetch().all().stream()
                .map(row -> {
                    Node d = (Node) row.get("d");
                    Node site = row.get("s") == null ? null : (Node) row.get("s");
                    return new TopologyDtos.DeviceNode(text(d, "id"), text(d, "name"), text(d, "kind"),
                            text(d, "siteId"), site == null ? "" : text(site, "name"), text(d, "managementIp"),
                            text(d, "expectedState"), text(d, "observedState"), text(d, "stateSource"),
                            text(d, "mode"), number(d, "x"), number(d, "y"),
                            ((Number) row.get("interfaceCount")).longValue(),
                            ((Number) row.get("openIncidents")).longValue());
                }).toList();
    }

    public long countDevices(String search, String kind, String siteId) {
        return neo4j.query("""
                MATCH (d:Device)
                WHERE ($search = '' OR toLower(d.name) CONTAINS toLower($search) OR d.managementIp CONTAINS $search)
                  AND ($kind = '' OR d.kind = $kind)
                  AND ($siteId = '' OR d.siteId = $siteId)
                RETURN count(d) AS count
                """).bindAll(Map.of("search", nullToEmpty(search), "kind", nullToEmpty(kind), "siteId", nullToEmpty(siteId)))
                .fetch().one().map(m -> ((Number) m.get("count")).longValue()).orElse(0L);
    }

    public Optional<TopologyDtos.DeviceDetail> device(String deviceId) {
        Optional<DeviceCore> core = neo4j.query("""
                MATCH (d:Device {id:$id}) OPTIONAL MATCH (d)-[:LOCATED_IN]->(s:Site)
                RETURN d, s
                """).bind(deviceId).to("id").fetch().one().map(row -> {
                    Node d = (Node) row.get("d");
                    Node s = row.get("s") == null ? null : (Node) row.get("s");
                    return new DeviceCore(new TopologyDtos.DeviceNode(text(d, "id"), text(d, "name"), text(d, "kind"),
                            text(d, "siteId"), s == null ? "" : text(s, "name"), text(d, "managementIp"),
                            text(d, "expectedState"), text(d, "observedState"), text(d, "stateSource"),
                            text(d, "mode"), number(d, "x"), number(d, "y"), 0, 0),
                            text(d, "vendor"), text(d, "model"), instant(d, "updatedAt"));
                });
        if (core.isEmpty()) {
            return Optional.empty();
        }
        DeviceCore c = core.get();
        List<TopologyDtos.InterfaceView> interfaces = neo4j.query("""
                MATCH (d:Device {id:$id})-[:HAS_INTERFACE]->(i:Interface)
                RETURN i ORDER BY i.ifIndex, i.name
                """).bind(deviceId).to("id").fetch().all().stream().map(row -> {
                    Node i = (Node) row.get("i");
                    return new TopologyDtos.InterfaceView(text(i, "id"), text(i, "name"), text(i, "deviceId"),
                            text(i, "ipv4"), integer(i, "ifIndex"), text(i, "adminState"), text(i, "expectedOperState"),
                            text(i, "observedOperState"), text(i, "stateSource"), integer(i, "speedMbps"));
                }).toList();
        List<TopologyDtos.RouteView> routes = neo4j.query("""
                MATCH (d:Device {id:$id})-[:ROUTES_TO]->(r:Route)
                RETURN r ORDER BY r.prefix
                """).bind(deviceId).to("id").fetch().all().stream().map(row -> {
                    Node r = (Node) row.get("r");
                    return new TopologyDtos.RouteView(text(r, "id"), text(r, "prefix"), text(r, "nextHop"),
                            text(r, "protocol"), text(r, "mode"), text(r, "source"));
                }).toList();
        List<TopologyDtos.PeerView> peers = neo4j.query("""
                MATCH (d:Device {id:$id})-[:PEERS_WITH]->(p:RoutingPeer)
                RETURN p ORDER BY p.protocol, p.id
                """).bind(deviceId).to("id").fetch().all().stream().map(row -> {
                    Node p = (Node) row.get("p");
                    return new TopologyDtos.PeerView(text(p, "id"), text(p, "protocol"), text(p, "area"),
                            text(p, "expectedState"), text(p, "observedState"), text(p, "mode"));
                }).toList();
        List<TopologyDtos.ConfigurationView> configs = configurations(deviceId);
        List<TopologyDtos.ServiceNode> services = neo4j.query("""
                MATCH (d:Device {id:$id})-[:SERVES]->(s:Service) RETURN s ORDER BY s.name
                """).bind(deviceId).to("id").fetch().all().stream().map(row -> {
                    Node s = (Node) row.get("s");
                    return new TopologyDtos.ServiceNode(text(s, "id"), text(s, "name"), text(s, "kind"),
                            integer(s, "port"), text(s, "deviceId"), bool(s, "critical"), text(s, "expectedState"),
                            text(s, "observedState"), text(s, "mode"));
                }).toList();
        List<TopologyDtos.LinkEdge> links = neo4j.query("""
                MATCH (d:Device {id:$id})-[:HAS_INTERFACE]->(mine:Interface)<-[:HAS_ENDPOINT]-(l:Link)
                      -[:HAS_ENDPOINT]->(other:Interface)<-[:HAS_INTERFACE]-(od:Device)
                RETURN l, mine, other, od ORDER BY l.id
                """).bind(deviceId).to("id").fetch().all().stream().map(row -> {
                    Node l = (Node) row.get("l");
                    Node mine = (Node) row.get("mine");
                    Node other = (Node) row.get("other");
                    Node od = (Node) row.get("od");
                    return new TopologyDtos.LinkEdge(text(l, "id"), text(l, "name"), deviceId, text(od, "id"),
                            text(mine, "id"), text(other, "id"), integer(l, "capacityMbps"), text(l, "expectedState"),
                            text(l, "observedState"), text(l, "mode"));
                }).toList();
        return Optional.of(new TopologyDtos.DeviceDetail(c.node().id(), c.node().name(), c.node().kind(),
                c.node().siteId(), c.node().siteName(), c.node().managementIp(), c.vendor(), c.model(),
                c.node().expectedState(), c.node().observedState(), c.node().stateSource(), c.node().mode(),
                c.updatedAt(), interfaces, routes, peers, configs, services, links));
    }

    public List<TopologyDtos.ConfigurationView> configurations(String deviceId) {
        return neo4j.query("""
                MATCH (d:Device {id:$id})-[:HAS_CONFIGURATION]->(c:ConfigurationSnapshot)
                RETURN c ORDER BY c.capturedAt DESC
                """).bind(deviceId).to("id").fetch().all().stream().map(row -> {
                    Node c = (Node) row.get("c");
                    return configurationView(text(c, "id"), text(c, "version"), instant(c, "capturedAt"),
                            text(c, "content"), bool(c, "redacted"), text(c, "sha256"));
                }).toList();
    }

    public Optional<TopologyDtos.ConfigurationView> configuration(String id) {
        return neo4j.query("""
                MATCH (c:ConfigurationSnapshot {id:$id}) RETURN c
                """).bind(id).to("id").fetch().one().map(row -> {
                    Node c = (Node) row.get("c");
                    return configurationView(text(c, "id"), text(c, "version"), instant(c, "capturedAt"),
                            text(c, "content"), bool(c, "redacted"), text(c, "sha256"));
                });
    }

    static TopologyDtos.ConfigurationView configurationView(String id, String version, Instant capturedAt,
            String content, boolean alreadyRedacted, String sha256) {
        ai.netsentinel.backend.telemetry.SyslogParser.Redacted safe = ai.netsentinel.backend.telemetry.SyslogParser
                .redact(content);
        return new TopologyDtos.ConfigurationView(id, version, capturedAt, safe.value(),
                alreadyRedacted || safe.changed(), sha256);
    }

    public List<TopologyDtos.PathView> paths(String sourceId, String targetId, int maxPaths) {
        List<TopologyDtos.PathView> paths = new ArrayList<>();
        var rows = neo4j.query("""
                MATCH (s:Device {id:$source}), (t:Device {id:$target})
                MATCH p=allShortestPaths((s)-[:HAS_INTERFACE|HAS_ENDPOINT*..40]-(t))
                WITH p LIMIT $limit
                RETURN [n IN nodes(p) WHERE n:Device | n.id] AS deviceIds,
                       [n IN nodes(p) WHERE n:Link | n.id] AS linkIds,
                       [n IN nodes(p) WHERE n:Link | n.observedState] AS linkStates
                """).bind(sourceId).to("source").bind(targetId).to("target")
                .bind(Math.min(10, Math.max(1, maxPaths))).to("limit")
                .fetch().all();
        for (var row : rows) {
            @SuppressWarnings("unchecked")
            List<String> devices = (List<String>) row.get("deviceIds");
            @SuppressWarnings("unchecked")
            List<String> links = (List<String>) row.get("linkIds");
            @SuppressWarnings("unchecked")
            List<String> states = (List<String>) row.get("linkStates");
            boolean observedDown = states != null && states.stream().anyMatch("DOWN"::equalsIgnoreCase);
            boolean unknown = states == null || states.stream().anyMatch("UNKNOWN"::equalsIgnoreCase);
            String assessment = observedDown ? "OBSERVED_DOWN_LINK_ON_PATH" : unknown ? "UNVERIFIED_OBSERVED_STATE" : "OBSERVED_UP";
            paths.add(new TopologyDtos.PathView(sourceId, targetId, devices == null ? List.of() : devices,
                    links == null ? List.of() : links, devices == null ? 0 : devices.size() - 1, assessment,
                    "PHYSICAL_TOPOLOGY_PATH",
                    List.of("Physical connectivity is not proof of routing reachability.",
                            "UNKNOWN means no live observation has been ingested for these links.",
                            "Traceroute/route evidence must corroborate this path before operational action.")));
        }
        return paths;
    }

    public TopologyDtos.BlastRadius blastRadius(String rootDeviceId) {
        List<String> affected = new ArrayList<>();
        List<String> services = new ArrayList<>();
        Map<String, Object> root = neo4j.query("MATCH (d:Device {id:$id}) RETURN d.name AS name")
                .bind(rootDeviceId).to("id").fetch().one().orElse(Map.of("name", rootDeviceId));
        var rows = neo4j.query("""
                MATCH p=(root:Device {id:$id})-[:HAS_INTERFACE|HAS_ENDPOINT*..20]-(other:Device)
                WHERE other <> root
                WITH other, min(length(p)) AS distance
                RETURN other.id AS id, other.name AS name, distance ORDER BY distance
                """).bind(rootDeviceId).to("id").fetch().all();
        for (var row : rows) {
            affected.add((String) row.get("name"));
        }
        var svcRows = neo4j.query("""
                MATCH (root:Device {id:$id})-[:HAS_INTERFACE|HAS_ENDPOINT*..20]-(other:Device)-[:SERVES]->(s:Service)
                RETURN DISTINCT s.name AS name, s.critical AS critical
                """).bind(rootDeviceId).to("id").fetch().all();
        for (var row : svcRows) {
            services.add((String) row.get("name") + (Boolean.TRUE.equals(row.get("critical")) ? " (critical)" : ""));
        }
        long alternates = neo4j.query("""
                MATCH (root:Device {id:$id})-[:HAS_INTERFACE]->(:Interface)<-[:HAS_ENDPOINT]-(:Link)
                RETURN count(DISTINCT root) AS c
                """).bind(rootDeviceId).to("id").fetch().one().map(m -> ((Number) m.get("c")).longValue()).orElse(0L);
        return new TopologyDtos.BlastRadius(rootDeviceId,
                "POTENTIAL physical blast radius from declared topology. Not a confirmed service impact.",
                affected.stream().distinct().toList(), services.stream().distinct().toList(), List.of(),
                (int) Math.max(0, alternates - 1),
                List.of("Calculated from DECLARED_TOPOLOGY with UNKNOWN observed state.",
                        "No alternate-path guarantee without live routing observations.",
                        "Confirmed impact requires probe/route evidence."));
    }

    public List<Map<String, Object>> snapshots() {
        return neo4j.query("""
                MATCH (n:Network)-[:HAS_SNAPSHOT]->(t:TopologySnapshot)
                RETURN t ORDER BY t.createdAt DESC
                """).fetch().all().stream().map(row -> {
                    Node t = (Node) row.get("t");
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", text(t, "id"));
                    m.put("version", text(t, "version"));
                    m.put("createdAt", instant(t, "createdAt"));
                    m.put("sourceMode", text(t, "sourceMode"));
                    m.put("deviceCount", integer(t, "deviceCount"));
                    m.put("linkCount", integer(t, "linkCount"));
                    m.put("note", text(t, "note"));
                    return m;
                }).toList();
    }

    public List<Map<String, Object>> incidentLinks(String deviceId) {
        return neo4j.query("""
                MATCH (i:Incident)-[:AFFECTS]->(d:Device {id:$id})
                RETURN i.id AS id, i.title AS title, i.status AS status, i.severity AS severity, i.createdAt AS createdAt
                ORDER BY i.createdAt DESC LIMIT 20
                """).bind(deviceId).to("id").fetch().all().stream().toList();
    }

    public List<Map<String, Object>> allDeviceOptions() {
        return neo4j.query("MATCH (d:Device) RETURN d.id AS id, d.name AS name, d.kind AS kind ORDER BY d.name")
                .fetch().all().stream().toList();
    }

    public Optional<String> deviceName(String deviceId) {
        return neo4j.query("MATCH (d:Device {id:$id}) RETURN d.name AS name")
                .bind(deviceId).to("id").fetch().one().map(m -> String.valueOf(m.get("name")));
    }

    public int deviceDegree(String deviceId) {
        return neo4j.query("""
                MATCH (d:Device {id:$id})-[:HAS_INTERFACE]->(:Interface)-[:CONNECTED_TO]-(other:Interface)
                      <-[:HAS_INTERFACE]-(peer:Device)
                RETURN count(DISTINCT peer) AS degree
                """).bind(deviceId).to("id").fetch().one()
                .map(m -> ((Number) m.get("degree")).intValue()).orElse(0);
    }

    public int serviceCount(String deviceId) {
        return neo4j.query("""
                MATCH (d:Device {id:$id})-[:SERVES]->(s:Service) RETURN count(s) AS count
                """).bind(deviceId).to("id").fetch().one()
                .map(m -> ((Number) m.get("count")).intValue()).orElse(0);
    }

    public java.util.Map<String, Object> counts() {
        java.util.Map<String, Object> counts = new java.util.LinkedHashMap<>();
        counts.put("devices", scalarCount("MATCH (n:Device) RETURN count(n) AS count"));
        counts.put("links", scalarCount("MATCH (n:Link) RETURN count(n) AS count"));
        counts.put("interfaces", scalarCount("MATCH (n:Interface) RETURN count(n) AS count"));
        counts.put("services", scalarCount("MATCH (n:Service) RETURN count(n) AS count"));
        counts.put("sites", scalarCount("MATCH (n:Site) RETURN count(n) AS count"));
        counts.put("snapshots", scalarCount("MATCH (n:TopologySnapshot) RETURN count(n) AS count"));
        return counts;
    }

    private long scalarCount(String query) {
        return neo4j.query(query).fetch().one()
                .map(m -> ((Number) m.get("count")).longValue()).orElse(0L);
    }

    private static String text(Node node, String key) {
        return node.containsKey(key) && !node.get(key).isNull() ? node.get(key).asString() : "";
    }

    private static int integer(Node node, String key) {
        return node.containsKey(key) && !node.get(key).isNull() ? node.get(key).asInt() : 0;
    }

    private static double number(Node node, String key) {
        return node.containsKey(key) && !node.get(key).isNull() ? node.get(key).asDouble() : 0d;
    }

    private static boolean bool(Node node, String key) {
        return node.containsKey(key) && !node.get(key).isNull() && node.get(key).asBoolean();
    }

    private static Instant instant(Node node, String key) {
        if (!node.containsKey(key) || node.get(key).isNull()) {
            return null;
        }
        org.neo4j.driver.Value value = node.get(key);
        try {
            return value.asZonedDateTime().toInstant();
        } catch (RuntimeException ignored) {
            // Fall through to other temporal representations.
        }
        try {
            return value.asLocalDateTime().toInstant(java.time.ZoneOffset.UTC);
        } catch (RuntimeException ignored) {
            // Fall through to string parsing.
        }
        try {
            return OffsetDateTime.parse(value.asString()).toInstant();
        } catch (DateTimeParseException ex) {
            try {
                return Instant.parse(value.asString());
            } catch (DateTimeParseException ex2) {
                return null;
            }
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record DeviceCore(TopologyDtos.DeviceNode node, String vendor, String model, Instant updatedAt) {
    }
}
