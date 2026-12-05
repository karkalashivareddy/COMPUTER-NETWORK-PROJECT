package ai.netsentinel.backend.graph;

import java.util.List;

public final class GraphSchema {

    private GraphSchema() {
    }

    public static final List<String> CONSTRAINTS = List.of(
            "CREATE CONSTRAINT user_id IF NOT EXISTS FOR (n:User) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT user_email IF NOT EXISTS FOR (n:User) REQUIRE n.email IS UNIQUE",
            "CREATE CONSTRAINT role_name IF NOT EXISTS FOR (n:Role) REQUIRE n.name IS UNIQUE",
            "CREATE CONSTRAINT network_id IF NOT EXISTS FOR (n:Network) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT site_id IF NOT EXISTS FOR (n:Site) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT device_id IF NOT EXISTS FOR (n:Device) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT device_name IF NOT EXISTS FOR (n:Device) REQUIRE n.name IS UNIQUE",
            "CREATE CONSTRAINT interface_id IF NOT EXISTS FOR (n:Interface) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT link_id IF NOT EXISTS FOR (n:Link) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT subnet_id IF NOT EXISTS FOR (n:Subnet) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT service_id IF NOT EXISTS FOR (n:Service) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT protocol_id IF NOT EXISTS FOR (n:Protocol) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT routing_peer_id IF NOT EXISTS FOR (n:RoutingPeer) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT route_id IF NOT EXISTS FOR (n:Route) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT config_snapshot_id IF NOT EXISTS FOR (n:ConfigurationSnapshot) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT topology_snapshot_id IF NOT EXISTS FOR (n:TopologySnapshot) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT incident_id IF NOT EXISTS FOR (n:Incident) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT fault_id IF NOT EXISTS FOR (n:Fault) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT symptom_id IF NOT EXISTS FOR (n:Symptom) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT evidence_id IF NOT EXISTS FOR (n:EvidenceReference) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT diagnosis_id IF NOT EXISTS FOR (n:Diagnosis) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT root_cause_id IF NOT EXISTS FOR (n:RootCauseCandidate) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT experiment_id IF NOT EXISTS FOR (n:Experiment) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT experiment_run_id IF NOT EXISTS FOR (n:ExperimentRun) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT model_version_id IF NOT EXISTS FOR (n:ModelVersion) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT recovery_action_id IF NOT EXISTS FOR (n:RecoveryAction) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT verification_id IF NOT EXISTS FOR (n:VerificationResult) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT audit_id IF NOT EXISTS FOR (n:AuditEvent) REQUIRE n.id IS UNIQUE",
            "CREATE CONSTRAINT note_id IF NOT EXISTS FOR (n:IncidentNote) REQUIRE n.id IS UNIQUE"
    );

    public static final List<String> INDEXES = List.of(
            "CREATE INDEX device_name_idx IF NOT EXISTS FOR (n:Device) ON (n.name)",
            "CREATE INDEX device_site_idx IF NOT EXISTS FOR (n:Device) ON (n.siteId)",
            "CREATE INDEX interface_device_idx IF NOT EXISTS FOR (n:Interface) ON (n.deviceId)",
            "CREATE INDEX service_device_idx IF NOT EXISTS FOR (n:Service) ON (n.deviceId)",
            "CREATE INDEX incident_status_idx IF NOT EXISTS FOR (n:Incident) ON (n.status)",
            "CREATE INDEX incident_severity_idx IF NOT EXISTS FOR (n:Incident) ON (n.severity)",
            "CREATE INDEX incident_created_idx IF NOT EXISTS FOR (n:Incident) ON (n.createdAt)",
            "CREATE INDEX evidence_incident_idx IF NOT EXISTS FOR (n:EvidenceReference) ON (n.incidentId)",
            "CREATE INDEX audit_time_idx IF NOT EXISTS FOR (n:AuditEvent) ON (n.occurredAt)",
            "CREATE INDEX experiment_status_idx IF NOT EXISTS FOR (n:Experiment) ON (n.status)",
            "CREATE INDEX recovery_status_idx IF NOT EXISTS FOR (n:RecoveryAction) ON (n.status)"
    );
}
