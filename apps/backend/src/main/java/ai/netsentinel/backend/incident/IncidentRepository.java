package ai.netsentinel.backend.incident;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.neo4j.driver.types.Node;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.ObjectMapper;

@Repository
public class IncidentRepository {

    private final Neo4jClient neo4j;
    private final ObjectMapper objectMapper;

    public IncidentRepository(Neo4jClient neo4j, ObjectMapper objectMapper) {
        this.neo4j = neo4j;
        this.objectMapper = objectMapper;
    }

    public String create(String title, String summary, String status, String severity, String mode, String faultClass,
            double confidence, String source, String owner, List<String> affectedDeviceIds) {
        String id = "inc-" + UUID.randomUUID();
        neo4j.query("""
                CREATE (i:Incident {
                  id:$id, title:$title, summary:$summary, status:$status, severity:$severity, mode:$mode,
                  faultClass:$faultClass, confidence:$confidence, source:$source, owner:$owner,
                  version:1, createdAt:datetime(), updatedAt:datetime(), detectedAt:datetime(), resolvedAt:null
                })
                """)
                .bindAll(Map.of("id", id, "title", title, "summary", summary == null ? "" : summary,
                        "status", status, "severity", severity, "mode", mode, "faultClass", faultClass,
                        "confidence", confidence, "source", source, "owner", owner == null ? "" : owner))
                .run();
        for (String deviceId : affectedDeviceIds == null ? List.<String>of() : affectedDeviceIds) {
            neo4j.query("""
                    MATCH (i:Incident {id:$id}), (d:Device {id:$deviceId})
                    MERGE (i)-[:AFFECTS]->(d)
                    """).bind(id).to("id").bind(deviceId).to("deviceId").run();
        }
        return id;
    }

    public long count(String status, String severity, String search) {
        return neo4j.query("""
                MATCH (i:Incident)
                WHERE ($status = '' OR i.status = $status)
                  AND ($severity = '' OR i.severity = $severity)
                  AND ($search = '' OR toLower(i.title) CONTAINS toLower($search)
                       OR toLower(i.summary) CONTAINS toLower($search) OR i.id = $search)
                RETURN count(i) AS count
                """).bindAll(Map.of("status", nullToEmpty(status), "severity", nullToEmpty(severity),
                        "search", nullToEmpty(search)))
                .fetch().one().map(m -> ((Number) m.get("count")).longValue()).orElse(0L);
    }

    public Map<String, Object> stats() {
        return neo4j.query("""
                MATCH (i:Incident)
                RETURN count(i) AS total,
                  sum(CASE WHEN i.status IN ['DETECTED','CORRELATED','DIAGNOSED','ACKNOWLEDGED','INVESTIGATING','MITIGATED'] THEN 1 ELSE 0 END) AS open,
                  sum(CASE WHEN i.status = 'RESOLVED' THEN 1 ELSE 0 END) AS resolved,
                  sum(CASE WHEN i.severity = 'CRITICAL' THEN 1 ELSE 0 END) AS critical,
                  sum(CASE WHEN i.severity = 'HIGH' THEN 1 ELSE 0 END) AS high
                """).fetch().one().orElse(Map.of());
    }    public List<Map<String, Object>> list(String status, String severity, String search, int page, int size) {
        return neo4j.query("""
                MATCH (i:Incident)
                WHERE ($status = '' OR i.status = $status)
                  AND ($severity = '' OR i.severity = $severity)
                  AND ($search = '' OR toLower(i.title) CONTAINS toLower($search)
                       OR toLower(i.summary) CONTAINS toLower($search) OR i.id = $search)
                OPTIONAL MATCH (i)-[:AFFECTS]->(d:Device)
                RETURN i, collect(d.name) AS devices
                ORDER BY i.createdAt DESC SKIP $skip LIMIT $limit
                """).bindAll(Map.of("status", nullToEmpty(status), "severity", nullToEmpty(severity),
                        "search", nullToEmpty(search), "skip", (long) page * size, "limit", size))
                .fetch().all().stream().map(row -> incidentView((Node) row.get("i"),
                        (List<String>) row.get("devices"))).toList();
    }

    public Optional<Map<String, Object>> find(String id) {
        return neo4j.query("""
                MATCH (i:Incident {id:$id})
                OPTIONAL MATCH (i)-[:AFFECTS]->(d:Device)
                WITH i, collect(d.name) AS devices
                OPTIONAL MATCH (i)-[:HAS_DIAGNOSIS]->(diag:Diagnosis)
                OPTIONAL MATCH (diag)-[:HAS_ROOT_CAUSE_CANDIDATE]->(rc:RootCauseCandidate)
                RETURN i, devices, diag, collect(rc) AS candidates
                """).bind(id).to("id").fetch().one().map(row -> {
                    Node i = (Node) row.get("i");
                    @SuppressWarnings("unchecked")
                    List<String> devices = (List<String>) row.get("devices");
                    Map<String, Object> view = incidentView(i, devices);
                    Node diag = row.get("diag") == null ? null : (Node) row.get("diag");
                    if (diag != null) {
                        Map<String, Object> diagnosis = new LinkedHashMap<>();
                        diagnosis.put("id", text(diag, "id"));
                        diagnosis.put("predictedClass", text(diag, "predictedClass"));
                        diagnosis.put("confidence", number(diag, "confidence"));
                        diagnosis.put("confidenceSemantics", text(diag, "confidenceSemantics"));
                        diagnosis.put("modelVersion", text(diag, "modelVersion"));
                        diagnosis.put("fusionMethod", text(diag, "fusionMethod"));
                        diagnosis.put("explanation", text(diag, "explanation"));
                        diagnosis.put("unknown", bool(diag, "unknown"));
                        diagnosis.put("mode", text(diag, "mode"));
                        diagnosis.put("createdAt", instant(diag, "createdAt"));
                        List<Map<String, Object>> candidates = new ArrayList<>();
                        @SuppressWarnings("unchecked")
                        List<Node> rcNodes = (List<Node>) row.get("candidates");
                        for (Node rc : rcNodes) {
                            if (rc == null) {
                                continue;
                            }
                            candidates.add(Map.of(
                                    "id", text(rc, "id"),
                                    "deviceId", text(rc, "deviceId"),
                                    "deviceName", text(rc, "deviceName"),
                                    "score", number(rc, "score"),
                                    "rationale", text(rc, "rationale"),
                                    "rank", integer(rc, "rank")));
                        }
                        diagnosis.put("rootCauseCandidates", candidates.stream()
                                .sorted(java.util.Comparator.comparingInt(m -> ((Number) m.get("rank")).intValue()))
                                .toList());
                        view.put("diagnosis", diagnosis);
                    }
                    return view;
                });
    }

    public int updateStatus(String id, int expectedVersion, String nextStatus, String actor, String note,
            String timestampField) {
        String setTimestamp = switch (timestampField) {
            case "acknowledgedAt" -> ", i.acknowledgedAt = coalesce(i.acknowledgedAt, datetime())";
            case "resolvedAt" -> ", i.resolvedAt = datetime()";
            case "mitigatedAt" -> ", i.mitigatedAt = datetime()";
            case "verifiedAt" -> ", i.verifiedAt = datetime()";
            default -> "";
        };
        return neo4j.query("""
                MATCH (i:Incident {id:$id})
                WHERE i.version = $expectedVersion
                SET i.status = $status, i.version = i.version + 1, i.updatedAt = datetime(),
                    i.lastActor = $actor, i.lastNote = $note
                """ + setTimestamp + """
                RETURN i.version AS version
                """).bindAll(Map.of("id", id, "expectedVersion", expectedVersion, "status", nextStatus,
                        "actor", nullToEmpty(actor), "note", nullToEmpty(note)))
                .fetch().one().map(m -> ((Number) m.get("version")).intValue()).orElse(0);
    }

    /** A closure transition is permitted only after a successful verification attached to an executed action. */
    public boolean hasSuccessfulRecoveryVerification(String incidentId) {
        return neo4j.query("""
                MATCH (i:Incident {id:$id})-[:MITIGATED_BY]->(r:RecoveryAction)-[:VERIFIED_BY]->(v:VerificationResult)
                WHERE r.status = 'EXECUTED' AND v.success = true
                RETURN count(v) > 0 AS verified
                """).bind(incidentId).to("id").fetch().one()
                .map(row -> Boolean.TRUE.equals(row.get("verified"))).orElse(false);
    }

    public void addNote(String incidentId, String noteId, String author, String body) {
        neo4j.query("""
                MATCH (i:Incident {id:$incidentId})
                CREATE (n:IncidentNote {id:$id, author:$author, body:$body, createdAt:datetime()})
                CREATE (i)-[:HAS_NOTE]->(n)
                """).bindAll(Map.of("incidentId", incidentId, "id", noteId, "author", nullToEmpty(author),
                        "body", nullToEmpty(body))).run();
    }

    public List<Map<String, Object>> notes(String incidentId) {
        return neo4j.query("""
                MATCH (i:Incident {id:$id})-[:HAS_NOTE]->(n:IncidentNote)
                RETURN n ORDER BY n.createdAt
                """).bind(incidentId).to("id").fetch().all().stream().map(row -> {
                    Node n = (Node) row.get("n");
                    return Map.<String, Object>of("id", text(n, "id"), "author", text(n, "author"),
                            "body", text(n, "body"), "createdAt", instant(n, "createdAt"));
                }).toList();
    }

    public void addEvidence(String incidentId, String diagnosisId, EvidenceRecord evidence) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("incidentId", incidentId);
        params.put("id", evidence.id());
        params.put("eventId", nullToEmpty(evidence.eventId()));
        params.put("kind", evidence.kind());
        params.put("summary", evidence.summary());
        params.put("source", evidence.source());
        params.put("observedAt", evidence.observedAt().toString());
        params.put("ingestedAt", evidence.ingestedAt().toString());
        params.put("supports", evidence.supports());
        params.put("confidence", evidence.confidence());
        params.put("mode", evidence.mode());
        params.put("freshness", evidence.freshness());
        params.put("rawRef", nullToEmpty(evidence.rawRef()));
        neo4j.query("""
                MATCH (i:Incident {id:$incidentId})
                CREATE (e:EvidenceReference {
                  id:$id, incidentId:$incidentId, eventId:$eventId, kind:$kind, summary:$summary, source:$source,
                  observedAt:datetime($observedAt), ingestedAt:datetime($ingestedAt), supports:$supports,
                  confidence:$confidence, mode:$mode, freshness:$freshness, rawRef:$rawRef
                })
                CREATE (i)-[:HAS_EVIDENCE]->(e)
                """)
                .bindAll(params)
                .run();
        if (diagnosisId != null) {
            String relationship = evidence.supports() ? "SUPPORTED_BY" : "CONTRADICTED_BY";
            neo4j.query("""
                    MATCH (d:Diagnosis {id:$diagnosisId}), (e:EvidenceReference {id:$evidenceId})
                    MERGE (d)-[r:""" + relationship + """
                    ]->(e)
                    """).bind(diagnosisId).to("diagnosisId").bind(evidence.id()).to("evidenceId").run();
        }
    }

    public List<Map<String, Object>> evidence(String incidentId) {
        return neo4j.query("""
                MATCH (i:Incident {id:$id})-[:HAS_EVIDENCE]->(e:EvidenceReference)
                RETURN e ORDER BY e.observedAt DESC
                """).bind(incidentId).to("id").fetch().all().stream().map(row -> {
                    Node e = (Node) row.get("e");
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", text(e, "id"));
                    m.put("eventId", text(e, "eventId"));
                    m.put("kind", text(e, "kind"));
                    m.put("summary", text(e, "summary"));
                    m.put("source", text(e, "source"));
                    m.put("observedAt", instant(e, "observedAt"));
                    m.put("ingestedAt", instant(e, "ingestedAt"));
                    m.put("supports", bool(e, "supports"));
                    m.put("confidence", number(e, "confidence"));
                    m.put("mode", text(e, "mode"));
                    m.put("freshness", text(e, "freshness"));
                    m.put("rawRef", text(e, "rawRef"));
                    return m;
                }).toList();
    }

    public String saveDiagnosis(String incidentId, DiagnosisRecord diagnosis) {
        String id = "diag-" + UUID.randomUUID();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("incidentId", incidentId);
        params.put("id", id);
        params.put("predictedClass", diagnosis.predictedClass());
        params.put("confidence", diagnosis.confidence());
        params.put("confidenceSemantics", diagnosis.confidenceSemantics());
        params.put("modelVersion", diagnosis.modelVersion());
        params.put("fusionMethod", diagnosis.fusionMethod());
        params.put("explanation", diagnosis.explanation());
        params.put("unknown", diagnosis.unknown());
        params.put("mode", diagnosis.mode());
        params.put("limitations", String.join(" | ", diagnosis.limitations()));
        neo4j.query("""
                MATCH (i:Incident {id:$incidentId})
                CREATE (d:Diagnosis {
                  id:$id, predictedClass:$predictedClass, confidence:$confidence,
                  confidenceSemantics:$confidenceSemantics, modelVersion:$modelVersion, fusionMethod:$fusionMethod,
                  explanation:$explanation, unknown:$unknown, mode:$mode, limitations:$limitations, createdAt:datetime()
                })
                CREATE (i)-[:HAS_DIAGNOSIS]->(d)
                SET i.faultClass = $predictedClass, i.confidence = $confidence, i.updatedAt = datetime(),
                    i.version = i.version + 1
                """)
                .bindAll(params)
                .run();
        int rank = 0;
        for (RootCauseRecord rc : diagnosis.rootCauses()) {
            rank++;
            String rcId = "rc-" + UUID.randomUUID();
            neo4j.query("""
                    MATCH (d:Diagnosis {id:$diagnosisId})
                    CREATE (rc:RootCauseCandidate {id:$id, deviceId:$deviceId, deviceName:$deviceName,
                      score:$score, rationale:$rationale, rank:$rank, mode:$mode, createdAt:datetime()})
                    CREATE (d)-[:HAS_ROOT_CAUSE_CANDIDATE]->(rc)
                    """).bindAll(Map.of("diagnosisId", id, "id", rcId, "deviceId", nullToEmpty(rc.deviceId()),
                            "deviceName", rc.deviceName(), "score", rc.score(), "rationale", rc.rationale(),
                            "rank", rank, "mode", diagnosis.mode())).run();
            if (rc.deviceId() != null && !rc.deviceId().isBlank()) {
                neo4j.query("""
                        MATCH (rc:RootCauseCandidate {id:$id}), (dev:Device {id:$deviceId})
                        MERGE (rc)-[:AFFECTS]->(dev)
                        """).bind(rcId).to("id").bind(rc.deviceId()).to("deviceId").run();
            }
        }
        return id;
    }

    // Recovery
    public String createRecovery(String incidentId, String actionType, String targetDeviceId, Map<String, Object> parameters,
            String rationale, String requestedBy) {
        String id = "rec-" + UUID.randomUUID();
        // Neo4j properties cannot be maps; persist the parameters as a JSON string
        // and rehydrate them in recoveryView().
        String parametersJson = objectMapper.writeValueAsString(parameters == null ? Map.of() : parameters);
        neo4j.query("""
                MATCH (i:Incident {id:$incidentId})
                CREATE (r:RecoveryAction {
                  id:$id, incidentId:$incidentId, actionType:$actionType, targetDeviceId:$targetDeviceId,
                  parameters:$parameters, rationale:$rationale, requestedBy:$requestedBy, status:'PROPOSED',
                  approvedBy:'', executedAt:null, failureReason:'', createdAt:datetime(), updatedAt:datetime(), version:1
                })
                CREATE (i)-[:MITIGATED_BY]->(r)
                """).bindAll(Map.of("id", id, "incidentId", incidentId, "actionType", actionType,
                        "targetDeviceId", nullToEmpty(targetDeviceId), "parameters", parametersJson,
                        "rationale", nullToEmpty(rationale), "requestedBy", nullToEmpty(requestedBy)))
                .run();
        return id;
    }

    public boolean updateRecoveryStatus(String id, String expectedStatus, String nextStatus, String actor,
            String failureReason) {
        return neo4j.query("""
                MATCH (r:RecoveryAction {id:$id})
                WHERE r.status = $expectedStatus
                SET r.status = $status, r.version = r.version + 1, r.updatedAt = datetime(),
                    r.approvedBy = CASE WHEN $status = 'APPROVED' THEN $actor ELSE r.approvedBy END,
                    r.executedAt = CASE WHEN $status = 'EXECUTED' THEN datetime() ELSE r.executedAt END,
                    r.failureReason = $failureReason
                RETURN r.id AS id
                """).bindAll(Map.of("id", id, "expectedStatus", expectedStatus, "status", nextStatus,
                        "actor", nullToEmpty(actor), "failureReason", nullToEmpty(failureReason)))
                .fetch().one().isPresent();
    }

    public Optional<Map<String, Object>> recovery(String id) {
        return neo4j.query("""
                MATCH (r:RecoveryAction {id:$id}) RETURN r
                """).bind(id).to("id").fetch().one().map(row -> recoveryView((Node) row.get("r")));
    }

    public List<Map<String, Object>> recoveries(String incidentId) {
        return neo4j.query("""
                MATCH (i:Incident {id:$id})-[:MITIGATED_BY]->(r:RecoveryAction) RETURN r ORDER BY r.createdAt DESC
                """).bind(incidentId).to("id").fetch().all().stream()
                .map(row -> recoveryView((Node) row.get("r"))).toList();
    }

    public List<Map<String, Object>> allRecoveries(int limit) {
        return neo4j.query("""
                MATCH (r:RecoveryAction) RETURN r ORDER BY r.createdAt DESC LIMIT $limit
                """).bind(Math.min(200, Math.max(1, limit))).to("limit").fetch().all().stream()
                .map(row -> recoveryView((Node) row.get("r"))).toList();
    }

    public String addVerification(String recoveryId, String incidentId, String probeType, String target,
            boolean success, String detail, String mode) {
        String id = "ver-" + UUID.randomUUID();
        neo4j.query("""
                MATCH (r:RecoveryAction {id:$recoveryId})
                CREATE (v:VerificationResult {id:$id, recoveryId:$recoveryId, incidentId:$incidentId,
                  probeType:$probeType, target:$target, success:$success, detail:$detail, mode:$mode, createdAt:datetime()})
                CREATE (r)-[:VERIFIED_BY]->(v)
                SET r.verificationStatus = CASE WHEN $success THEN 'PASS' ELSE 'FAIL' END
                """).bindAll(Map.of("id", id, "recoveryId", recoveryId, "incidentId", nullToEmpty(incidentId),
                        "probeType", probeType, "target", target, "success", success,
                        "detail", nullToEmpty(detail), "mode", mode)).run();
        return id;
    }

    public List<Map<String, Object>> verifications(String recoveryId) {
        return neo4j.query("""
                MATCH (r:RecoveryAction {id:$id})-[:VERIFIED_BY]->(v:VerificationResult)
                RETURN v ORDER BY v.createdAt DESC
                """).bind(recoveryId).to("id").fetch().all().stream().map(row -> {
                    Node v = (Node) row.get("v");
                    return Map.<String, Object>of("id", text(v, "id"), "probeType", text(v, "probeType"),
                            "target", text(v, "target"), "success", bool(v, "success"), "detail", text(v, "detail"),
                            "mode", text(v, "mode"), "createdAt", instant(v, "createdAt"));
                }).toList();
    }

    private Map<String, Object> incidentView(Node i, List<String> devices) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", text(i, "id"));
        m.put("title", text(i, "title"));
        m.put("summary", text(i, "summary"));
        m.put("status", text(i, "status"));
        m.put("severity", text(i, "severity"));
        m.put("mode", text(i, "mode"));
        m.put("faultClass", text(i, "faultClass"));
        m.put("confidence", number(i, "confidence"));
        m.put("source", text(i, "source"));
        m.put("owner", text(i, "owner"));
        m.put("version", integer(i, "version"));
        m.put("createdAt", instant(i, "createdAt"));
        m.put("updatedAt", instant(i, "updatedAt"));
        m.put("detectedAt", instant(i, "detectedAt"));
        m.put("resolvedAt", instant(i, "resolvedAt"));
        m.put("affectedDevices", devices == null ? List.of() : devices.stream().filter(d -> d != null).toList());
        return m;
    }

    private Map<String, Object> recoveryView(Node r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", text(r, "id"));
        m.put("incidentId", text(r, "incidentId"));
        m.put("actionType", text(r, "actionType"));
        m.put("targetDeviceId", text(r, "targetDeviceId"));
        m.put("parameters", parseParameters(r));
        m.put("rationale", text(r, "rationale"));
        m.put("requestedBy", text(r, "requestedBy"));
        m.put("approvedBy", text(r, "approvedBy"));
        m.put("status", text(r, "status"));
        m.put("failureReason", text(r, "failureReason"));
        m.put("verificationStatus", text(r, "verificationStatus"));
        m.put("createdAt", instant(r, "createdAt"));
        m.put("executedAt", instant(r, "executedAt"));
        m.put("version", integer(r, "version"));
        return m;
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

    private Map<String, Object> parseParameters(Node node) {
        if (!node.containsKey("parameters") || node.get("parameters").isNull()) {
            return Map.of();
        }
        String raw = node.get("parameters").asString();
        if (raw.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(raw, objectMapper.getTypeFactory()
                    .constructMapType(LinkedHashMap.class, String.class, Object.class));
        } catch (RuntimeException ex) {
            return Map.of("raw", raw);
        }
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
            return value.asLocalDateTime().toInstant(ZoneOffset.UTC);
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

    public record EvidenceRecord(String id, String eventId, String kind, String summary, String source,
            Instant observedAt, Instant ingestedAt, boolean supports, double confidence, String mode, String freshness,
            String rawRef) {
    }

    public record RootCauseRecord(String deviceId, String deviceName, double score, String rationale) {
    }

    public record DiagnosisRecord(String predictedClass, double confidence, String confidenceSemantics,
            String modelVersion, String fusionMethod, String explanation, boolean unknown, String mode,
            List<String> limitations, List<RootCauseRecord> rootCauses) {
    }
}
