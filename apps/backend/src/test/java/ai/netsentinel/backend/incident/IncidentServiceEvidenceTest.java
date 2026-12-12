package ai.netsentinel.backend.incident;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.ConflictException;
import ai.netsentinel.backend.realtime.EventStreamService;
import ai.netsentinel.backend.telemetry.TelemetryRepository;

class IncidentServiceEvidenceTest {

    @Test
    void doesNotMarkIncidentVerifiedWithoutSuccessfulIndependentRecoveryEvidence() {
        IncidentRepository incidents = mock(IncidentRepository.class);
        when(incidents.find("inc-1")).thenReturn(Optional.of(Map.of("id", "inc-1", "status", "MITIGATED",
                "version", 2)));
        when(incidents.hasSuccessfulRecoveryVerification("inc-1")).thenReturn(false);
        IncidentService service = new IncidentService(incidents, mock(TelemetryRepository.class),
                mock(AuditService.class), mock(EventStreamService.class));

        assertThatThrownBy(() -> service.transition("inc-1",
                new IncidentDtos.TransitionRequest(2, "VERIFIED", "operator says it is fixed")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("successful independent recovery verification");

        verify(incidents, never()).updateStatus(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }
}
