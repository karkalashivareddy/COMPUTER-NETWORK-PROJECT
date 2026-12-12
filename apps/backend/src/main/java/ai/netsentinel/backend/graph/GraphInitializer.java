package ai.netsentinel.backend.graph;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import ai.netsentinel.backend.config.AppProperties;

import org.springframework.data.neo4j.core.Neo4jClient;

@Component
@Order(1)
public class GraphInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GraphInitializer.class);

    private final Neo4jClient neo4j;
    private final UserGraphRepository users;
    private final AppProperties properties;

    public GraphInitializer(Neo4jClient neo4j, UserGraphRepository users, AppProperties properties) {
        this.neo4j = neo4j;
        this.users = users;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            ensureSchema();
            seedUsers();
            seedTopology();
        } catch (Exception ex) {
            log.warn("Neo4j initialization deferred: {} — application starts in DEGRADED mode. Readiness will remain false until Neo4j is available.",
                    ex.getMessage());
        }
    }

    private void ensureSchema() {
        for (String statement : GraphSchema.CONSTRAINTS) {
            neo4j.query(statement).run();
        }
        for (String statement : GraphSchema.INDEXES) {
            neo4j.query(statement).run();
        }
        log.info("Neo4j schema constraints/indexes ensured ({} constraints, {} indexes)",
                GraphSchema.CONSTRAINTS.size(), GraphSchema.INDEXES.size());
    }

    private void seedUsers() {
        if (!properties.devSeed()) {
            log.info("Development seed disabled; no demo users created.");
            return;
        }
        String password = properties.bootstrapAdminPassword();
        if (password == null || password.isBlank()) {
            log.info("Development user seed skipped because NETSENTINEL_BOOTSTRAP_ADMIN_PASSWORD is not configured.");
            return;
        }
        users.mergeRole("ADMIN");
        users.mergeRole("OPERATOR");
        users.mergeRole("ANALYST");
        users.mergeRole("VIEWER");
        users.createUserIfAbsent("usr-admin", "admin@netsentinel.local", "Platform Administrator", password, "ADMIN", "OPERATOR", "ANALYST", "VIEWER");
        users.createUserIfAbsent("usr-operator", "operator@netsentinel.local", "Network Operator", password, "OPERATOR", "ANALYST", "VIEWER");
        users.createUserIfAbsent("usr-analyst", "analyst@netsentinel.local", "Network Analyst", password, "ANALYST", "VIEWER");
        users.createUserIfAbsent("usr-viewer", "viewer@netsentinel.local", "Read-only Viewer", password, "VIEWER");
        log.info("Development seed accounts were created where absent; existing account credentials and roles were preserved.");
    }

    private void seedTopology() {
        Long networks = neo4j.query("MATCH (n:Network) RETURN count(n) AS count")
                .fetch().one().map(m -> ((Number) m.get("count")).longValue()).orElse(0L);
        if (networks > 0) {
            return;
        }

        neo4j.query("""
                MERGE (n:Network {id:'net-lab-001'})
                SET n.name='NetSentinel Lab', n.cidr='10.10.0.0/16', n.mode='SIMULATED',
                    n.source='DECLARED_TOPOLOGY', n.createdAt=datetime(), n.updatedAt=datetime()
                MERGE (hq:Site {id:'site-hq'}) SET hq.name='HQ Lab', hq.code='HQ', hq.location='Isolated virtual lab'
                MERGE (br:Site {id:'site-branch'}) SET br.name='Branch Lab', br.code='BR', br.location='Isolated virtual lab'
                MERGE (n)-[:HAS_SITE]->(hq)
                MERGE (n)-[:HAS_SITE]->(br)
                MERGE (s1:Subnet {id:'subnet-transit'}) SET s1.cidr='10.10.0.0/24', s1.name='Transit', s1.vlan=0
                MERGE (s2:Subnet {id:'subnet-services'}) SET s2.cidr='10.10.20.0/24', s2.name='Services', s2.vlan=20
                MERGE (s3:Subnet {id:'subnet-clients'}) SET s3.cidr='10.10.30.0/24', s3.name='Clients', s3.vlan=30
                MERGE (n)-[:HAS_SUBNET]->(s1)
                MERGE (n)-[:HAS_SUBNET]->(s2)
                MERGE (n)-[:HAS_SUBNET]->(s3)
                """).run();

        List<Map<String, Object>> devices = List.of(
                device("dev-edge-r1", "edge-r1", "ROUTER", "10.10.0.1", "FRRouting", "frr-9.x", "site-hq", 80, 260, "UP"),
                device("dev-core-r1", "core-r1", "ROUTER", "10.10.0.2", "FRRouting", "frr-9.x", "site-hq", 320, 150, "UP"),
                device("dev-core-r2", "core-r2", "ROUTER", "10.10.0.3", "FRRouting", "frr-9.x", "site-hq", 320, 370, "UP"),
                device("dev-access-r1", "access-r1", "ROUTER", "10.10.0.4", "FRRouting", "frr-9.x", "site-hq", 600, 140, "UP"),
                device("dev-access-r2", "access-r2", "ROUTER", "10.10.0.5", "FRRouting", "frr-9.x", "site-branch", 600, 400, "UP"),
                device("dev-dns-srv", "dns-srv", "HOST", "10.10.20.10", "Linux", "Ubuntu 24.04", "site-hq", 900, 90, "UP"),
                device("dev-web-srv", "web-srv", "HOST", "10.10.20.20", "Linux", "Ubuntu 24.04", "site-hq", 900, 200, "UP"),
                device("dev-client-1", "client-1", "HOST", "10.10.30.11", "Linux", "Ubuntu 24.04", "site-branch", 900, 330, "UP"),
                device("dev-client-2", "client-2", "HOST", "10.10.30.12", "Linux", "Ubuntu 24.04", "site-branch", 900, 420, "UP"),
                device("dev-traffic-gen", "traffic-gen", "HOST", "10.10.30.50", "Linux", "Ubuntu 24.04", "site-branch", 900, 510, "UP"));

        neo4j.query("""
                UNWIND $devices AS d
                MERGE (dev:Device {id:d.id})
                ON CREATE SET dev.observedState='UNKNOWN', dev.stateSource='DECLARED_TOPOLOGY',
                    dev.mode='SIMULATED', dev.updatedAt=datetime()
                SET dev.name=d.name, dev.kind=d.kind, dev.managementIp=d.managementIp, dev.vendor=d.vendor,
                    dev.model=d.model, dev.expectedState=d.expectedState, dev.x=d.x, dev.y=d.y,
                    dev.declaredUpdatedAt=datetime()
                WITH dev, d
                MATCH (site:Site {id:d.siteId})
                MERGE (dev)-[:LOCATED_IN]->(site)
                WITH dev
                MATCH (n:Network {id:'net-lab-001'})
                MERGE (n)-[:CONTAINS]->(dev)
                """).bind(devices).to("devices").run();

        List<Map<String, Object>> interfaces = List.of(
                iface("if-edge-r1-eth1", "dev-edge-r1", "eth1", "10.10.1.1/30", "subnet-transit", 1, "UP"),
                iface("if-edge-r1-eth2", "dev-edge-r1", "eth2", "10.10.2.1/30", "subnet-transit", 2, "UP"),
                iface("if-core-r1-eth1", "dev-core-r1", "eth1", "10.10.1.2/30", "subnet-transit", 1, "UP"),
                iface("if-core-r1-eth2", "dev-core-r1", "eth2", "10.10.3.1/30", "subnet-transit", 2, "UP"),
                iface("if-core-r1-eth3", "dev-core-r1", "eth3", "10.10.5.1/30", "subnet-transit", 3, "UP"),
                iface("if-core-r2-eth1", "dev-core-r2", "eth1", "10.10.2.2/30", "subnet-transit", 1, "UP"),
                iface("if-core-r2-eth2", "dev-core-r2", "eth2", "10.10.4.1/30", "subnet-transit", 2, "UP"),
                iface("if-core-r2-eth3", "dev-core-r2", "eth3", "10.10.5.2/30", "subnet-transit", 3, "UP"),
                iface("if-access-r1-eth1", "dev-access-r1", "eth1", "10.10.3.2/30", "subnet-transit", 1, "UP"),
                iface("if-access-r1-eth2", "dev-access-r1", "eth2", "10.10.20.1/24", "subnet-services", 2, "UP"),
                iface("if-access-r1-eth3", "dev-access-r1", "eth3", "10.10.20.2/24", "subnet-services", 3, "UP"),
                iface("if-access-r2-eth1", "dev-access-r2", "eth1", "10.10.4.2/30", "subnet-transit", 1, "UP"),
                iface("if-access-r2-eth2", "dev-access-r2", "eth2", "10.10.30.1/24", "subnet-clients", 2, "UP"),
                iface("if-access-r2-eth3", "dev-access-r2", "eth3", "10.10.30.2/24", "subnet-clients", 3, "UP"),
                iface("if-access-r2-eth4", "dev-access-r2", "eth4", "10.10.30.3/24", "subnet-clients", 4, "UP"),
                iface("if-dns-eth0", "dev-dns-srv", "eth0", "10.10.20.10/24", "subnet-services", 1, "UP"),
                iface("if-web-eth0", "dev-web-srv", "eth0", "10.10.20.20/24", "subnet-services", 1, "UP"),
                iface("if-client1-eth0", "dev-client-1", "eth0", "10.10.30.11/24", "subnet-clients", 1, "UP"),
                iface("if-client2-eth0", "dev-client-2", "eth0", "10.10.30.12/24", "subnet-clients", 1, "UP"),
                iface("if-traffic-eth0", "dev-traffic-gen", "eth0", "10.10.30.50/24", "subnet-clients", 1, "UP"));

        neo4j.query("""
                UNWIND $interfaces AS i
                MATCH (d:Device {id:i.deviceId})
                MERGE (iface:Interface {id:i.id})
                ON CREATE SET iface.observedOperState='UNKNOWN', iface.stateSource='DECLARED_TOPOLOGY',
                    iface.mode='SIMULATED', iface.updatedAt=datetime()
                SET iface.name=i.name, iface.deviceId=i.deviceId, iface.ipv4=i.ipv4, iface.ifIndex=i.ifIndex,
                    iface.adminState='UP', iface.expectedOperState=i.expectedState, iface.speedMbps=1000,
                    iface.declaredUpdatedAt=datetime()
                MERGE (d)-[:HAS_INTERFACE]->(iface)
                WITH iface, i
                MATCH (s:Subnet {id:i.subnetId})
                MERGE (iface)-[:MEMBER_OF]->(s)
                """).bind(interfaces).to("interfaces").run();

        List<Map<String, Object>> links = List.of(
                link("lnk-01", "edge-r1/eth1 ↔ core-r1/eth1", "if-edge-r1-eth1", "if-core-r1-eth1", 1000),
                link("lnk-02", "edge-r1/eth2 ↔ core-r2/eth1", "if-edge-r1-eth2", "if-core-r2-eth1", 1000),
                link("lnk-03", "core-r1/eth2 ↔ access-r1/eth1", "if-core-r1-eth2", "if-access-r1-eth1", 1000),
                link("lnk-04", "core-r2/eth2 ↔ access-r2/eth1", "if-core-r2-eth2", "if-access-r2-eth1", 1000),
                link("lnk-05", "core-r1/core-r2 peer", "if-core-r1-eth3", "if-core-r2-eth3", 10000),
                link("lnk-06", "access-r1 ↔ DNS", "if-access-r1-eth2", "if-dns-eth0", 1000),
                link("lnk-07", "access-r1 ↔ Web", "if-access-r1-eth3", "if-web-eth0", 1000),
                link("lnk-08", "access-r2 ↔ client-1", "if-access-r2-eth2", "if-client1-eth0", 1000),
                link("lnk-09", "access-r2 ↔ client-2", "if-access-r2-eth3", "if-client2-eth0", 1000),
                link("lnk-10", "access-r2 ↔ traffic-gen", "if-access-r2-eth4", "if-traffic-eth0", 1000));

        neo4j.query("""
                UNWIND $links AS l
                MERGE (link:Link {id:l.id})
                ON CREATE SET link.observedState='UNKNOWN', link.stateSource='DECLARED_TOPOLOGY',
                    link.mode='SIMULATED', link.updatedAt=datetime()
                SET link.name=l.name, link.capacityMbps=l.capacityMbps, link.expectedState='UP',
                    link.declaredUpdatedAt=datetime()
                WITH link, l
                MATCH (a:Interface {id:l.a}), (b:Interface {id:l.b})
                MERGE (link)-[:HAS_ENDPOINT]->(a)
                MERGE (link)-[:HAS_ENDPOINT]->(b)
                MERGE (a)-[:CONNECTED_TO]->(b)
                MERGE (b)-[:CONNECTED_TO]->(a)
                """).bind(links).to("links").run();

        List<Map<String, Object>> services = List.of(
                Map.of("id", "svc-dns", "name", "DNS resolver", "kind", "DNS", "port", 53, "deviceId", "dev-dns-srv",
                        "expectedState", "UP", "critical", true),
                Map.of("id", "svc-http", "name", "Service health API", "kind", "HTTP", "port", 80, "deviceId", "dev-web-srv",
                        "expectedState", "UP", "critical", true),
                Map.of("id", "svc-ssh", "name", "Lab management SSH", "kind", "SSH", "port", 22, "deviceId", "dev-edge-r1",
                        "expectedState", "UP", "critical", false));

        neo4j.query("""
                UNWIND $services AS s
                MATCH (d:Device {id:s.deviceId})
                MERGE (svc:Service {id:s.id})
                ON CREATE SET svc.observedState='UNKNOWN', svc.stateSource='DECLARED_TOPOLOGY',
                    svc.mode='SIMULATED', svc.updatedAt=datetime()
                SET svc.name=s.name, svc.kind=s.kind, svc.port=s.port, svc.deviceId=s.deviceId,
                    svc.expectedState=s.expectedState, svc.critical=s.critical,
                    svc.declaredUpdatedAt=datetime()
                MERGE (d)-[:SERVES]->(svc)
                MERGE (svc)-[:RUNS_ON]->(d)
                """).bind(services).to("services").run();

        List<Map<String, Object>> protocols = List.of(
                Map.of("id", "proto-ospf", "name", "OSPF", "layer", "L3", "number", 89),
                Map.of("id", "proto-bgp", "name", "BGP", "layer", "L7", "number", 179),
                Map.of("id", "proto-icmp", "name", "ICMP", "layer", "L3", "number", 1),
                Map.of("id", "proto-dns", "name", "DNS", "layer", "L7", "number", 53),
                Map.of("id", "proto-tcp", "name", "TCP", "layer", "L4", "number", 6),
                Map.of("id", "proto-http", "name", "HTTP", "layer", "L7", "number", 80));
        neo4j.query("""
                UNWIND $protocols AS p
                MERGE (proto:Protocol {id:p.id}) SET proto.name=p.name, proto.layer=p.layer, proto.number=p.number
                """).bind(protocols).to("protocols").run();

        String[] peerDevices = { "dev-core-r1", "dev-core-r2", "dev-access-r1", "dev-access-r2", "dev-edge-r1" };
        int peerIndex = 0;
        for (String deviceId : peerDevices) {
            neo4j.query("""
                    MATCH (d:Device {id:$deviceId}), (p:Protocol {id:'proto-ospf'})
                    MERGE (rp:RoutingPeer {id:$id})
                    ON CREATE SET rp.observedState='UNKNOWN', rp.mode='SIMULATED', rp.updatedAt=datetime()
                    SET rp.deviceId=$deviceId, rp.protocol='OSPF', rp.area='0.0.0.0', rp.expectedState='FULL',
                        rp.declaredUpdatedAt=datetime()
                    MERGE (d)-[:PEERS_WITH]->(rp)
                    MERGE (rp)-[:USES_PROTOCOL]->(p)
                    """).bind(deviceId).to("deviceId").bind("peer-ospf-" + (++peerIndex)).to("id").run();
        }

        List<Map<String, Object>> routes = List.of(
                Map.of("id", "route-edge-default-1", "deviceId", "dev-edge-r1", "prefix", "0.0.0.0/0", "nextHop", "10.10.1.2", "protocol", "STATIC"),
                Map.of("id", "route-edge-default-2", "deviceId", "dev-edge-r1", "prefix", "0.0.0.0/0", "nextHop", "10.10.2.2", "protocol", "STATIC"),
                Map.of("id", "route-core-r1-services", "deviceId", "dev-core-r1", "prefix", "10.10.20.0/24", "nextHop", "10.10.3.2", "protocol", "OSPF"),
                Map.of("id", "route-core-r2-clients", "deviceId", "dev-core-r2", "prefix", "10.10.30.0/24", "nextHop", "10.10.4.2", "protocol", "OSPF"),
                Map.of("id", "route-core-r1-peer", "deviceId", "dev-core-r1", "prefix", "10.10.4.0/30", "nextHop", "10.10.5.2", "protocol", "OSPF"),
                Map.of("id", "route-core-r2-peer", "deviceId", "dev-core-r2", "prefix", "10.10.3.0/30", "nextHop", "10.10.5.1", "protocol", "OSPF"));
        neo4j.query("""
                UNWIND $routes AS r
                MATCH (d:Device {id:r.deviceId})
                MERGE (route:Route {id:r.id})
                SET route.prefix=r.prefix, route.nextHop=r.nextHop, route.protocol=r.protocol,
                    route.mode='SIMULATED', route.source='DECLARED_TOPOLOGY'
                MERGE (d)-[:ROUTES_TO]->(route)
                """).bind(routes).to("routes").run();

        neo4j.query("""
                MATCH (n:Network {id:'net-lab-001'})
                MERGE (t:TopologySnapshot {id:'topo-lab-v1'})
                SET t.version='lab-v1', t.createdAt=datetime(), t.sourceMode='DECLARED_TOPOLOGY',
                    t.deviceCount=10, t.linkCount=10, t.note='Intended lab topology. Not a live observation.'
                MERGE (n)-[:HAS_SNAPSHOT]->(t)
                """).run();

        List<Map<String, Object>> configs = List.of(
                config("cfg-edge-r1-v1", "dev-edge-r1", "edge-r1", "2026-12-01T00:00:00Z", """
                        hostname edge-r1
                        interface eth1 ip address 10.10.1.1/30
                        interface eth2 ip address 10.10.2.1/30
                        ip route 0.0.0.0/0 10.10.1.2
                        ip route 0.0.0.0/0 10.10.2.2
                        ! secrets redacted
                        """),
                config("cfg-core-r1-v1", "dev-core-r1", "core-r1", "2026-12-01T00:00:00Z", """
                        hostname core-r1
                        interface eth1 ip address 10.10.1.2/30
                        interface eth2 ip address 10.10.3.1/30
                        interface eth3 ip address 10.10.5.1/30
                        router ospf
                          network 10.10.0.0/16 area 0
                        ! secrets redacted
                        """),
                config("cfg-access-r1-v1", "dev-access-r1", "access-r1", "2026-12-01T00:00:00Z", """
                        hostname access-r1
                        interface eth1 ip address 10.10.3.2/30
                        interface eth2 ip address 10.10.20.1/24
                        router ospf
                          network 10.10.0.0/16 area 0
                        ! secrets redacted
                        """));
        neo4j.query("""
                UNWIND $configs AS c
                MATCH (d:Device {id:c.deviceId})
                MERGE (cfg:ConfigurationSnapshot {id:c.id})
                SET cfg.version='v1', cfg.deviceName=c.deviceName, cfg.capturedAt=datetime(c.capturedAt),
                    cfg.content=c.content, cfg.redacted=true, cfg.mode='SIMULATED', cfg.sha256=c.sha256
                MERGE (d)-[:HAS_CONFIGURATION]->(cfg)
                """).bind(configs).to("configs").run();

        log.info("Seeded declared lab topology: 10 devices, 19 interfaces, 10 links, 3 services, 6 routes. Mode=SIMULATED, observed state=UNKNOWN.");
    }

    private static Map<String, Object> device(String id, String name, String kind, String ip, String vendor, String model,
            String siteId, int x, int y, String expectedState) {
        return Map.of("id", id, "name", name, "kind", kind, "managementIp", ip, "vendor", vendor, "model", model,
                "siteId", siteId, "x", x, "y", y, "expectedState", expectedState);
    }

    private static Map<String, Object> iface(String id, String deviceId, String name, String ipv4, String subnetId,
            int ifIndex, String expectedState) {
        return Map.of("id", id, "deviceId", deviceId, "name", name, "ipv4", ipv4, "subnetId", subnetId,
                "ifIndex", ifIndex, "expectedState", expectedState);
    }

    private static Map<String, Object> link(String id, String name, String a, String b, int capacity) {
        return Map.of("id", id, "name", name, "a", a, "b", b, "capacityMbps", capacity);
    }

    private static Map<String, Object> config(String id, String deviceId, String deviceName, String capturedAt,
            String content) {
        return Map.of("id", id, "deviceId", deviceId, "deviceName", deviceName, "capturedAt", capturedAt,
                "content", content, "sha256", Integer.toHexString(content.hashCode()));
    }
}
