package ai.netsentinel.backend.ml;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import ai.netsentinel.backend.config.AppProperties;

/**
 * Client for the Python ML service. The wire contract is owned by
 * apps/ml-service/app/schemas/contracts.py; fields are snake_case and unknown
 * fields are rejected by the service (extra="forbid"), so this client only
 * sends the declared request shape.
 */
@Service
public class MlClient {

    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final String baseUrl;

    public MlClient(AppProperties properties, ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(12));
        this.baseUrl = properties.mlServiceUrl();
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.objectMapper = objectMapper;
    }

    public boolean isReady() {
        try {
            JsonNode node = client.get().uri("/api/v1/ready").retrieve().body(JsonNode.class);
            return node != null && "ready".equalsIgnoreCase(node.path("status").asText())
                    && node.path("model_loaded").asBoolean(false);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public MlPrediction predict(String episodeId, Map<String, Double> numericFeatures, List<String> logMessages,
            Map<String, Object> topologyContext) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("episode_id", episodeId);
        body.put("features", numericFeatures);
        body.put("log_messages", logMessages.stream().limit(100).toList());
        body.put("recent_events", List.of());
        body.put("topology_context", topologyStruct(topologyContext));
        body.put("metadata", Map.of("requested_by", "netsentinel-backend"));

        JsonNode node = client.post().uri("/api/v1/predict").body(body).retrieve().body(JsonNode.class);
        if (node == null) {
            throw new IllegalStateException("ML service returned an empty prediction");
        }
        return mapPrediction(node);
    }

    public JsonNode models() {
        return client.get().uri("/api/v1/models").retrieve().body(JsonNode.class);
    }

    public Map<String, Object> health() {
        try {
            JsonNode node = client.get().uri("/api/v1/health").retrieve().body(JsonNode.class);
            return Map.of("available", true, "baseUrl", baseUrl,
                    "response", objectMapper.convertValue(node, Map.class));
        } catch (RuntimeException ex) {
            return Map.of("available", false, "baseUrl", baseUrl, "error", String.valueOf(ex.getMessage()));
        }
    }

    private static Map<String, Object> topologyStruct(Map<String, Object> context) {
        Map<String, Object> struct = new LinkedHashMap<>();
        if (context != null) {
            struct.put("nodes_total", intOrNull(context.get("nodes_total")));
            struct.put("links_total", intOrNull(context.get("links_total")));
            struct.put("affected_nodes", stringList(context.get("affected_nodes")));
            struct.put("affected_links", stringList(context.get("affected_links")));
            struct.put("recent_changes", stringList(context.get("recent_changes")));
        } else {
            struct.put("nodes_total", null);
            struct.put("links_total", null);
            struct.put("affected_nodes", List.of());
            struct.put("affected_links", List.of());
            struct.put("recent_changes", List.of());
        }
        return struct;
    }

    private static Integer intOrNull(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
            return result;
        }
        return List.of();
    }

    private MlPrediction mapPrediction(JsonNode node) {
        String predictedClass = text(node, "predicted_class", "predictedClass", "unknown");
        boolean unknown = node.path("unknown").asBoolean(false) || "unknown".equalsIgnoreCase(predictedClass);

        List<Candidate> candidates = new ArrayList<>();
        JsonNode ranked = node.has("ranked_candidates") ? node.get("ranked_candidates") : node.path("rankedCandidates");
        double topScore = 0d;
        String topSemantics = "model_score_not_calibrated";
        if (ranked != null && ranked.isArray()) {
            int index = 0;
            for (JsonNode item : ranked) {
                double score = item.path("score").asDouble(item.path("confidence").asDouble(0d));
                if (index == 0) {
                    topScore = score;
                }
                candidates.add(new Candidate(text(item, "fault_class", "class", "predicted_class", "unknown"), score,
                        text(item, "confidence_semantics", "confidenceSemantics", "")));
                index++;
            }
            if (!ranked.isEmpty()) {
                topSemantics = text(ranked.get(0), "confidence_semantics", "confidenceSemantics",
                        "model_score_not_calibrated");
            }
        }

        List<String> evidence = new ArrayList<>();
        JsonNode evidenceNode = node.has("evidence") ? node.get("evidence") : node.path("evidence");
        if (evidenceNode != null && evidenceNode.isArray()) {
            for (JsonNode item : evidenceNode) {
                if (item.isTextual()) {
                    evidence.add(item.asText());
                } else {
                    String detail = text(item, "detail", "summary", "message", "");
                    if (!detail.isBlank()) {
                        evidence.add("[" + text(item, "type", "source", "evidence") + "] " + detail);
                    }
                }
            }
        }

        List<String> limitations = stringList(node.get("limitations"));

        Map<String, Double> contributions = new LinkedHashMap<>();
        JsonNode contributionsNode = node.has("feature_contributions") ? node.get("feature_contributions")
                : node.path("featureContributions");
        if (contributionsNode != null && contributionsNode.isArray()) {
            for (JsonNode item : contributionsNode) {
                if (item.isObject()) {
                    String feature = text(item, "feature", "name", "");
                    if (!feature.isBlank() && item.path("contribution").isNumber()) {
                        contributions.put(feature, item.path("contribution").asDouble());
                    }
                }
            }
        } else if (contributionsNode != null && contributionsNode.isObject()) {
            contributionsNode.properties().forEach(entry -> {
                if (entry.getValue().isNumber()) {
                    contributions.put(entry.getKey(), entry.getValue().asDouble());
                }
            });
        }

        String modelVersion = text(node, "model_version", "modelVersion", "unknown");
        String inferenceTimestamp = text(node, "inference_timestamp", "inferenceTimestamp", Instant.now().toString());
        String fusion = text(node, "fusion_method", "fusionMethod", "python_rules_0.35+model_0.65");
        return new MlPrediction(predictedClass, topScore, topSemantics, modelVersion, candidates, evidence,
                contributions, limitations, unknown, fusion, inferenceTimestamp, node);
    }

    private static String text(JsonNode node, String... fields) {
        String fallback = "";
        for (String field : fields) {
            if (node != null && node.hasNonNull(field)) {
                return node.get(field).asText();
            }
        }
        return fallback;
    }

    private static List<String> stringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        node.forEach(item -> result.add(item.asText()));
        return result;
    }

    public record Candidate(String faultClass, double score, String rationale) {
    }

    public record MlPrediction(String predictedClass, double confidence, String confidenceSemantics,
            String modelVersion, List<Candidate> rankedCandidates, List<String> evidence,
            Map<String, Double> contributions, List<String> limitations, boolean unknown, String fusionMethod,
            String inferenceTimestamp, JsonNode raw) {
    }
}
