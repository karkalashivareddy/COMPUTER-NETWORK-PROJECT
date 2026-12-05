package ai.netsentinel.backend.diagnosis;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public final class DiagnosisDtos {

    private DiagnosisDtos() {
    }

    public record DiagnosisRequest(
            @Size(max = 120) String deviceId,
            @Min(1) @Max(1440) Integer windowMinutes,
            boolean createIncident,
            @Size(max = 200) String title,
            @Size(max = 120) String experimentId) {
        public int window() {
            return windowMinutes == null ? 30 : windowMinutes;
        }
    }

    public record CandidateView(String deviceId, String deviceName, double score, String rationale, int rank) {
    }

    public record EvidenceView(String id, String eventId, String kind, String summary, String source,
            Instant observedAt, boolean supports, double confidence, String mode, String freshness) {
    }

    public record MlStatus(boolean available, String modelVersion, String error, String note) {
    }

    public record DiagnosisResponse(String id, Instant createdAt, String mode, String predictedClass,
            String classDescription, double confidence, String confidenceSemantics, boolean unknown,
            String modelVersion, String fusionMethod, String explanation, List<CandidateView> rootCauseCandidates,
            List<EvidenceView> evidence, List<EvidenceView> contradictingEvidence, List<String> affectedDevices,
            List<String> affectedServices, List<String> limitations, String topologySource, String incidentId,
            MlStatus ml, Map<String, Double> featureContributions, Map<String, Double> features) {
    }

    public record ClassifyRequest(Map<String, Double> numericFeatures, List<String> logMessages,
            Map<String, Object> topologyContext, String episodeId) {
    }
}
