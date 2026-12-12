package ai.netsentinel.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import ai.netsentinel.backend.common.Exceptions.ForbiddenOperationException;
import ai.netsentinel.backend.realtime.EventStreamService;

class TelemetryProvenanceTest {

    private static final String ACTOR = "collector-operator@example.test";

    @Test
    void rejectsCallerForgedLiveEventsWithoutWriting() {
        TelemetryRepository repository = mock(TelemetryRepository.class);
        TelemetryService service = service(repository);

        assertThatThrownBy(() -> service.ingest(request(OperatingMode.LIVE, "forged-provenance", "run-1"), ACTOR))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("REPLAY or SIMULATED only");

        verify(repository, never()).insertEvents(anyList());
        verify(repository, never()).existingEventIds(anyList());
    }

    @Test
    void acceptedReplayUsesAuthenticatedSourceAndServerProvenanceAndDropsUnverifiedRun() {
        TelemetryRepository repository = mock(TelemetryRepository.class);
        when(repository.existingEventIds(anyList())).thenReturn(List.of());
        TelemetryService service = service(repository);

        TelemetryDtos.IngestResult result = service.ingest(
                request(OperatingMode.REPLAY, "LIVE", "sim-offline-v1"), ACTOR);

        ArgumentCaptor<List<NormalizedEvent>> events = ArgumentCaptor.forClass(List.class);
        verify(repository).insertEvents(events.capture());
        NormalizedEvent stored = events.getValue().getFirst();
        assertThat(stored.sourceId()).isEqualTo("user:" + ACTOR);
        assertThat(stored.provenance()).isEqualTo("AUTHENTICATED_SESSION_API");
        assertThat(stored.mode()).isEqualTo(OperatingMode.REPLAY);
        assertThat(stored.experimentId()).isEmpty();
        assertThat(result.experimentId()).isNull();
        assertThat(result.note()).contains("caller values were ignored")
                .contains("no server-verified experiment/run registry");
    }

    @Test
    void typedProbeAndMeasurementModesRejectLiveAndPersistAuthenticatedSourceForReplay() {
        TelemetryRepository repository = mock(TelemetryRepository.class);
        TelemetryService service = service(repository);
        TelemetryDtos.ProbeRequest liveProbe = new TelemetryDtos.ProbeRequest("ICMP", "forged-source", "lab-host",
                null, null, Instant.now(), true, 1, 0, 0, "ok", "run-1", "LIVE", OperatingMode.LIVE);
        TelemetryDtos.MeasurementRequest liveMeasurement = new TelemetryDtos.MeasurementRequest("dev-r1", null,
                "latency_ms", 1d, "ms", Instant.now(), "run-1", "LIVE", OperatingMode.LIVE);

        assertThatThrownBy(() -> service.ingestProbe(liveProbe, ACTOR))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("REPLAY or SIMULATED only");
        assertThatThrownBy(() -> service.ingestMeasurement(liveMeasurement, ACTOR))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("REPLAY or SIMULATED only");
        verify(repository, never()).insertProbe(org.mockito.ArgumentMatchers.any());
        verify(repository, never()).insertMeasurement(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());

        TelemetryDtos.ProbeRequest replayProbe = new TelemetryDtos.ProbeRequest("ICMP", "forged-source", "lab-host",
                null, null, Instant.now(), true, 1, 0, 0, "ok", "run-1", "LIVE", OperatingMode.REPLAY);
        service.ingestProbe(replayProbe, ACTOR);
        ArgumentCaptor<TelemetryRepository.ProbeObservation> probe = ArgumentCaptor.forClass(
                TelemetryRepository.ProbeObservation.class);
        verify(repository).insertProbe(probe.capture());
        assertThat(probe.getValue().sourceId()).isEqualTo("user:" + ACTOR);
        assertThat(probe.getValue().provenance()).isEqualTo("AUTHENTICATED_SESSION_API");
        assertThat(probe.getValue().mode()).isEqualTo("REPLAY");
        assertThat(probe.getValue().experimentId()).isEmpty();

        TelemetryDtos.MeasurementRequest replayMeasurement = new TelemetryDtos.MeasurementRequest("dev-r1", "eth0",
                "latency_ms", 1d, "ms", Instant.now(), "run-1", "LIVE", OperatingMode.REPLAY);
        TelemetryDtos.MeasurementResult measurementResult = service.ingestMeasurement(replayMeasurement, ACTOR);
        verify(repository).insertMeasurement(anyString(), eq("user:" + ACTOR), eq("dev-r1"), eq("eth0"),
                eq("latency_ms"), eq(1d), eq("ms"), org.mockito.ArgumentMatchers.any(Instant.class), eq(""),
                eq("AUTHENTICATED_SESSION_API"), eq("REPLAY"));
        assertThat(measurementResult.note()).contains("no server-verified experiment/run registry");
    }

    @Test
    void rejectsMissingModeInsteadOfDefaultingToLive() {
        TelemetryService service = service(mock(TelemetryRepository.class));

        assertThatThrownBy(() -> service.ingest(request(null, null, null), ACTOR))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("explicit REPLAY or SIMULATED mode");
    }

    @Test
    void rejectsTelemetryWithoutAuthenticatedSourceIdentity() {
        TelemetryRepository repository = mock(TelemetryRepository.class);
        TelemetryService service = service(repository);

        assertThatThrownBy(() -> service.ingest(request(OperatingMode.REPLAY, null, null), " "))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessageContaining("authenticated source identity");
        verify(repository, never()).insertEvents(anyList());
    }

    private static TelemetryService service(TelemetryRepository repository) {
        return new TelemetryService(new SyslogParser(JsonMapper.builder().build()), repository,
                mock(EventStreamService.class));
    }

    private static IngestionRequest request(OperatingMode mode, String provenance, String experimentId) {
        IngestionRequest.EventInput event = new IngestionRequest.EventInput("event-1", "forged-source", "dev-r1",
                "eth1", null, Instant.now(), EventCategory.ROUTING, "OSPF", Severity.INFO, "ADJACENCY",
                "neighbor 10.0.0.2 state changed to full", null, Map.of("kind", "fixture"), null, null);
        return new IngestionRequest(List.of(event), provenance, mode, experimentId);
    }
}
