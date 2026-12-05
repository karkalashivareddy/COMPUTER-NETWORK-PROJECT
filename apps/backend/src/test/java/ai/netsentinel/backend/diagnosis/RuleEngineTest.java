package ai.netsentinel.backend.diagnosis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ai.netsentinel.backend.domain.FaultClass;

class RuleEngineTest {

    private final RuleEngine engine = new RuleEngine();

    @Test
    void linkDownEventProducesLinkFailureWithEvidence() {
        RuleEngine.RuleEvaluation result = engine.evaluate(
                List.of(Map.of("eventType", "LINK_DOWN", "severity", "ERROR", "deviceId", "r1",
                        "message", "GigabitEthernet0/1 changed state to down")),
                List.of());

        assertThat(result.predictedClass()).isEqualTo(FaultClass.LINK_FAILURE);
        assertThat(result.unknown()).isFalse();
        assertThat(result.rationale()).anyMatch(text -> text.contains("LINK_DOWN"));
        assertThat(result.score()).isGreaterThan(0.2);
    }

    @Test
    void noObservationsYieldsUnknownRatherThanHealthy() {
        RuleEngine.RuleEvaluation result = engine.evaluate(List.of(), List.of());

        assertThat(result.predictedClass()).isEqualTo(FaultClass.UNKNOWN);
        assertThat(result.unknown()).isTrue();
        assertThat(result.score()).isZero();
    }

    @Test
    void highLatencyMeasurementIsDetected() {
        RuleEngine.RuleEvaluation result = engine.evaluate(List.of(),
                List.of(Map.of("metric", "latency_ms", "average", 180.0, "maximum", 240.0)));

        assertThat(result.predictedClass()).isEqualTo(FaultClass.HIGH_LATENCY);
        assertThat(result.rationale().getFirst()).contains("latency_ms");
    }

    @Test
    void cleanWindowIsHealthyWithExplicitSemantics() {
        RuleEngine.RuleEvaluation result = engine.evaluate(
                List.of(Map.of("eventType", "INTERFACE_UP", "severity", "INFO", "deviceId", "r1",
                        "message", "interface up")),
                List.of(Map.of("metric", "latency_ms", "average", 12.0, "maximum", 30.0)));

        assertThat(result.predictedClass()).isEqualTo(FaultClass.HEALTHY);
        assertThat(result.confidenceSemantics()).contains("NOT_CALIBRATED");
    }

    @Test
    void normalizesCommonModelLabels() {
        assertThat(DiagnosisService.normalizeClass("link_failure")).isEqualTo(FaultClass.LINK_FAILURE);
        assertThat(DiagnosisService.normalizeClass("Link Down")).isEqualTo(FaultClass.LINK_FAILURE);
        assertThat(DiagnosisService.normalizeClass("normal")).isEqualTo(FaultClass.HEALTHY);
        assertThat(DiagnosisService.normalizeClass("something-new")).isEqualTo(FaultClass.UNKNOWN);
        assertThat(DiagnosisService.normalizeClass(null)).isEqualTo(FaultClass.UNKNOWN);
    }
}
