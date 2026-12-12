package ai.netsentinel.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tools.jackson.databind.json.JsonMapper;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;
import ai.netsentinel.backend.realtime.EventStreamService;

class TelemetryPrivacyNotificationTest {

    @Test
    void telemetryStreamPublishesOnlyMinimalRefetchNotification() throws Exception {
        TelemetryRepository repository = mock(TelemetryRepository.class);
        when(repository.existingEventIds(anyList())).thenReturn(List.of());
        EventStreamService stream = mock(EventStreamService.class);
        TelemetryService service = new TelemetryService(new SyslogParser(JsonMapper.builder().build()), repository,
                stream);
        Instant observedAt = Instant.parse("2026-12-11T00:00:00Z");
        IngestionRequest.EventInput event = new IngestionRequest.EventInput("evt-privacy-1", "forged-source",
                "dev-r1", "eth0", "password: raw-secret-value", observedAt, EventCategory.ROUTING,
                "OSPF", Severity.ERROR, "OSPF_NEIGHBOR_DOWN", "password: message-secret-value", null,
                Map.of("accessToken", "attribute-secret-value", "private", "must-not-be-broadcast"), null, null);
        IngestionRequest request = new IngestionRequest(List.of(event), "forged", OperatingMode.REPLAY, "forged-run");

        service.ingest(request, "operator@example.test");

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(stream).publish(eq("telemetry.event"), payload.capture());
        assertThat(payload.getValue()).isInstanceOf(Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> envelope = (Map<String, Object>) payload.getValue();
        assertThat(envelope).containsOnlyKeys("eventId", "observedAt", "category", "severity", "mode",
                "refetchRequired");
        assertThat(envelope).containsEntry("eventId", "evt-privacy-1")
                .containsEntry("observedAt", observedAt)
                .containsEntry("category", "ROUTING")
                .containsEntry("severity", "ERROR")
                .containsEntry("mode", "REPLAY")
                .containsEntry("refetchRequired", true);

        String serialized = JsonMapper.builder().build().writeValueAsString(envelope);
        assertThat(serialized).doesNotContain("raw-secret-value", "message-secret-value", "attribute-secret-value",
                "must-not-be-broadcast", "forged-source", "operator@example.test", "accessToken", "sourceId",
                "message", "rawMessage", "attributes");
    }
}
