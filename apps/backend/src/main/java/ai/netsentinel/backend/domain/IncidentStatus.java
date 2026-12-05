package ai.netsentinel.backend.domain;

import java.util.EnumSet;
import java.util.Set;

public enum IncidentStatus {
    DETECTED,
    CORRELATED,
    DIAGNOSED,
    ACKNOWLEDGED,
    INVESTIGATING,
    MITIGATED,
    VERIFIED,
    RESOLVED;

    public Set<IncidentStatus> allowedNext() {
        return switch (this) {
            case DETECTED -> EnumSet.of(CORRELATED, ACKNOWLEDGED);
            case CORRELATED -> EnumSet.of(DIAGNOSED, ACKNOWLEDGED, INVESTIGATING);
            case DIAGNOSED -> EnumSet.of(ACKNOWLEDGED, INVESTIGATING, MITIGATED);
            case ACKNOWLEDGED -> EnumSet.of(INVESTIGATING, MITIGATED);
            case INVESTIGATING -> EnumSet.of(MITIGATED);
            case MITIGATED -> EnumSet.of(VERIFIED, INVESTIGATING, RESOLVED);
            case VERIFIED -> EnumSet.of(RESOLVED, INVESTIGATING);
            case RESOLVED -> EnumSet.of(INVESTIGATING);
        };
    }

    public boolean canTransitionTo(IncidentStatus next) {
        if (this == RESOLVED && next == INVESTIGATING) {
            return true; // explicit reopen
        }
        return allowedNext().contains(next);
    }
}
