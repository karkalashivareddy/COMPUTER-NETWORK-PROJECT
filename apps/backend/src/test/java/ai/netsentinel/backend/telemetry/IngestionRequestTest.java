package ai.netsentinel.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.stream.IntStream;
import java.util.Set;

import org.junit.jupiter.api.Test;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;
import jakarta.validation.Validation;

class IngestionRequestTest {

    @Test
    void acceptsBoundedNestedJsonAttributes() {
        request(Map.of("label", "edge-1", "values", java.util.Arrays.asList(1, 2.5, true, null))).validateAttributes();
    }

    @Test
    void rejectsAttributeTreesWithTooManyNodes() {
        Map<String, Object> attributes = new LinkedHashMap<>();
        IntStream.range(0, 128).forEach(index -> attributes.put("key-" + index, index));

        assertThatThrownBy(() -> request(attributes).validateAttributes())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than 128 values");
    }

    @Test
    void rejectsOversizedMapAndListBeforeQueueingAllChildren() {
        Map<String, Object> largeMap = new LinkedHashMap<>();
        IntStream.range(0, 100_000).forEach(index -> largeMap.put("key-" + index, index));
        List<Object> largeList = new ArrayList<>(IntStream.range(0, 100_000).boxed().toList());

        assertThatThrownBy(() -> request(largeMap).validateAttributes())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than 128 values");
        assertThatThrownBy(() -> request(Map.of("items", largeList)).validateAttributes())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than 128 values");
    }

    @Test
    void rejectsAttributeTreesDeeperThanFourLevels() {
        Map<String, Object> attributes = Map.of("a", Map.of("b", Map.of("c", Map.of("d", "too deep"))));

        assertThatThrownBy(() -> request(attributes).validateAttributes())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nested more than 4 levels");
    }

    @Test
    void rejectsExcessiveAttributeTextAndNonFiniteNumbers() {
        assertThatThrownBy(() -> request(Map.of("value", "x".repeat(4096))).validateAttributes())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than 4096 text characters");
        assertThatThrownBy(() -> request(Map.of("value", Double.NaN)).validateAttributes())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("finite numbers");
    }

    @Test
    void validatesCorrelationIdLengthThroughBeanValidation() {
        IngestionRequest.EventInput event = new IngestionRequest.EventInput("event-1", "source-1", null, null,
                null, Instant.parse("2026-12-11T00:00:00Z"), EventCategory.ROUTING, "OSPF", Severity.INFO,
                "ADJACENCY", "neighbor changed", "c".repeat(129), Map.of(), null, null);
        IngestionRequest ingestion = new IngestionRequest(List.of(event), null, OperatingMode.REPLAY, null);

        try (var factory = Validation.buildDefaultValidatorFactory()) {
            Set<jakarta.validation.ConstraintViolation<IngestionRequest>> violations =
                    factory.getValidator().validate(ingestion);
            assertThat(violations).anySatisfy(violation -> assertThat(violation.getPropertyPath().toString())
                    .contains("correlationId"));
        }
    }

    @Test
    void rejectsNonFiniteAndOutOfRangeMeasurements() {
        assertThatThrownBy(() -> measurement(Double.NaN))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("finite");
        assertThatThrownBy(() -> measurement(Double.POSITIVE_INFINITY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("finite");
        assertThatThrownBy(() -> measurement(1.0e12 + 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("+/-1e12");
        assertThat(measurement(-1.0e12).value()).isEqualTo(-1.0e12);
    }

    private static TelemetryDtos.MeasurementRequest measurement(Double value) {
        return new TelemetryDtos.MeasurementRequest("device-1", "eth0", "latency_ms", value, "ms",
                Instant.parse("2026-12-11T00:00:00Z"), null, null, OperatingMode.REPLAY);
    }

    private static IngestionRequest request(Map<String, Object> attributes) {
        IngestionRequest.EventInput event = new IngestionRequest.EventInput("event-1", "source-1", null, null,
                null, Instant.parse("2026-12-11T00:00:00Z"), EventCategory.ROUTING, "OSPF", Severity.INFO,
                "ADJACENCY", "neighbor changed", null, attributes, null, null);
        return new IngestionRequest(List.of(event), null, OperatingMode.REPLAY, null);
    }
}
