package ai.netsentinel.backend.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IncidentStatusTest {

    @Test
    void diagnosisCanMoveToAcknowledgedOrMitigatedButNotResolved() {
        assertThat(IncidentStatus.DIAGNOSED.canTransitionTo(IncidentStatus.ACKNOWLEDGED)).isTrue();
        assertThat(IncidentStatus.DIAGNOSED.canTransitionTo(IncidentStatus.MITIGATED)).isTrue();
        assertThat(IncidentStatus.DIAGNOSED.canTransitionTo(IncidentStatus.RESOLVED)).isFalse();
    }

    @Test
    void resolvedIncidentCanOnlyBeReopenedToInvestigating() {
        assertThat(IncidentStatus.RESOLVED.canTransitionTo(IncidentStatus.INVESTIGATING)).isTrue();
        assertThat(IncidentStatus.RESOLVED.canTransitionTo(IncidentStatus.MITIGATED)).isFalse();
    }

    @Test
    void mitigatedRequiresVerificationBeforeResolvedOrAllowsReturn() {
        assertThat(IncidentStatus.MITIGATED.canTransitionTo(IncidentStatus.VERIFIED)).isTrue();
        assertThat(IncidentStatus.MITIGATED.canTransitionTo(IncidentStatus.RESOLVED)).isTrue();
        assertThat(IncidentStatus.MITIGATED.canTransitionTo(IncidentStatus.INVESTIGATING)).isTrue();
    }

    @Test
    void verifiedCanResolveOrReopen() {
        assertThat(IncidentStatus.VERIFIED.canTransitionTo(IncidentStatus.RESOLVED)).isTrue();
        assertThat(IncidentStatus.VERIFIED.canTransitionTo(IncidentStatus.INVESTIGATING)).isTrue();
    }
}
