package ai.netsentinel.backend.recovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.LabUnavailableException;
import ai.netsentinel.backend.config.AppProperties;
import ai.netsentinel.backend.incident.IncidentDtos;
import ai.netsentinel.backend.incident.IncidentRepository;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

class RecoveryServiceCapabilitiesTest {

    @Test
    void noActionsAreAdvertisedUntilSupportedAdapterAndVerificationExist() {
        RecoveryService recovery = recovery(false, mock(IncidentRepository.class));

        assertThat(recovery.allowedActions()).isEmpty();
    }

    @Test
    void rejectsBGPAndOSPFProposalsBeforeLookingUpIncident() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        RecoveryService recovery = recovery(false, incidents);

        assertThatThrownBy(() -> recovery.propose("inc-1", new IncidentDtos.RecoveryRequest(
                "BGP_SESSION_RESET", "dev-core-r1", Map.of(), "reset the peer")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No executable actions are registered");
        assertThatThrownBy(() -> recovery.propose("inc-1", new IncidentDtos.RecoveryRequest(
                "OSPF_PROCESS_RESTART", "dev-core-r1", Map.of(), "restart the process")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No executable actions are registered");

        verify(incidents, never()).find("inc-1");
        verify(incidents, never()).createRecovery(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyMap(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void executionRemainsFailClosedWhenLabControlIsDisabled() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        when(incidents.recovery("rec-1")).thenReturn(Optional.of(Map.of("id", "rec-1", "status", "APPROVED")));
        RecoveryService recovery = recovery(false, incidents);

        assertThatThrownBy(() -> recovery.execute("rec-1")).isInstanceOf(LabUnavailableException.class)
                .hasMessageContaining("was not executed");
        verify(incidents, never()).updateRecoveryStatus(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("EXECUTED"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void refusesToVerifyOldExecutionRecordsFromUnrelatedGenericProbeHistory() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        TelemetryRepository telemetry = mock(TelemetryRepository.class);
        when(incidents.recovery("rec-1")).thenReturn(Optional.of(Map.of(
                "id", "rec-1", "status", "EXECUTED", "targetDeviceId", "dev-edge-r1",
                "incidentId", "inc-1")));
        RecoveryService recovery = recovery(false, incidents, telemetry);

        assertThatThrownBy(() -> recovery.verify("rec-1", new IncidentDtos.VerifyRequest("", 3)))
                .isInstanceOf(LabUnavailableException.class)
                .hasMessageContaining("scenario-specific verifier");
        verify(telemetry, never()).latestProbes(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt());
        verify(incidents, never()).addVerification(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    private static RecoveryService recovery(boolean labControlEnabled, IncidentRepository incidents) {
        return recovery(labControlEnabled, incidents, mock(TelemetryRepository.class));
    }

    private static RecoveryService recovery(boolean labControlEnabled, IncidentRepository incidents,
            TelemetryRepository telemetry) {
        AppProperties properties = new AppProperties("jdbc:clickhouse://localhost:8123/netsentinel", "netsentinel",
                "test-secret", "http://localhost:18000", false, "", "http://localhost:15180",
                labControlEnabled, Duration.ofHours(8), 500, 1000, 90);
        return new RecoveryService(incidents, telemetry, mock(AuditService.class),
                mock(EventStreamService.class), properties);
    }
}
