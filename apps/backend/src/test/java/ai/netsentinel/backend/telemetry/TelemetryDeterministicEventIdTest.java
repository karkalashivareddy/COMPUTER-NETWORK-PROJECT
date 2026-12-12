package ai.netsentinel.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tools.jackson.databind.json.JsonMapper;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;
import ai.netsentinel.backend.realtime.EventStreamService;

class TelemetryDeterministicEventIdTest {

    @Test
    void parserDerivesStableOpaqueIdWhenObservedAtIsMissingAndCanonicalizesAttributeMapOrder() {
        SyslogParser parser = new SyslogParser(JsonMapper.builder().build());
        Map<String, Object> firstAttributes = new LinkedHashMap<>();
        firstAttributes.put("z", 2);
        firstAttributes.put("a", 1);
        Map<String, Object> reorderedAttributes = new LinkedHashMap<>();
        reorderedAttributes.put("a", 1);
        reorderedAttributes.put("z", 2);
        IngestionRequest.EventInput first = event(null, "user:operator-a", null, firstAttributes);
        IngestionRequest.EventInput retry = event(null, "user:operator-a", null, reorderedAttributes);

        NormalizedEvent original = parser.parse(first, "AUTHENTICATED_SESSION_API", OperatingMode.REPLAY, "");
        NormalizedEvent repeated = parser.parse(retry, "AUTHENTICATED_SESSION_API", OperatingMode.REPLAY, "");
        NormalizedEvent otherSource = parser.parse(event(null, "user:operator-b", null, firstAttributes),
                "AUTHENTICATED_SESSION_API", OperatingMode.REPLAY, "");

        assertThat(original.eventId()).matches("sha256:[0-9a-f]{64}").isEqualTo(repeated.eventId());
        assertThat(otherSource.eventId()).isNotEqualTo(original.eventId());
        assertThat(original.observedAt()).isNotEqualTo(repeated.observedAt());
    }

    @Test
    void telemetryRetriesWithoutCallerIdReuseTheSameIdentityButSeparateAuthenticatedSources() {
        TelemetryRepository repository = mock(TelemetryRepository.class);
        when(repository.existingEventIds(anyList())).thenReturn(List.of());
        TelemetryService service = new TelemetryService(new SyslogParser(JsonMapper.builder().build()), repository,
                mock(EventStreamService.class));
        IngestionRequest request = new IngestionRequest(
                List.of(event(null, "forged-source", null, Map.of("kind", "retry-test"))),
                "forged-provenance", OperatingMode.REPLAY, null);

        service.ingest(request, "operator-a@example.test");
        service.ingest(request, "operator-a@example.test");
        service.ingest(request, "operator-b@example.test");

        ArgumentCaptor<List<NormalizedEvent>> writes = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.times(3)).insertEvents(writes.capture());
        List<List<NormalizedEvent>> insertedBatches = writes.getAllValues();
        String firstId = insertedBatches.get(0).getFirst().eventId();
        String retryId = insertedBatches.get(1).getFirst().eventId();
        String otherSourceId = insertedBatches.get(2).getFirst().eventId();

        assertThat(firstId).isEqualTo(retryId);
        assertThat(otherSourceId).isNotEqualTo(firstId);
        assertThat(insertedBatches.get(0).getFirst().observedAt())
                .isNotEqualTo(insertedBatches.get(1).getFirst().observedAt());
    }

    @Test
    void parserPreservesCallerSuppliedEventId() {
        SyslogParser parser = new SyslogParser(JsonMapper.builder().build());

        NormalizedEvent event = parser.parse(event("collector-event-7", "user:operator-a", Instant.EPOCH, Map.of()),
                "AUTHENTICATED_SESSION_API", OperatingMode.REPLAY, "");

        assertThat(event.eventId()).isEqualTo("collector-event-7");
    }

    private static IngestionRequest.EventInput event(String eventId, String sourceId, Instant observedAt,
            Map<String, Object> attributes) {
        return new IngestionRequest.EventInput(eventId, sourceId, "edge-r1", "eth0", null, observedAt,
                EventCategory.INTERFACE, "ETHERNET", Severity.WARNING, "LINK_DOWN",
                "interface eth0 changed state to down", null, attributes, null, null);
    }
}
