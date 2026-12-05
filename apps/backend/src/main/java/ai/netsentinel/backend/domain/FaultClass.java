package ai.netsentinel.backend.domain;

public enum FaultClass {
    HEALTHY("Healthy operation"),
    LINK_FAILURE("Physical or administrative link failure"),
    ROUTER_UNAVAILABLE("Router unavailable"),
    PACKET_LOSS("Packet loss and link degradation"),
    HIGH_LATENCY("Excessive latency"),
    CONGESTION("Network congestion"),
    DNS_FAILURE("DNS service failure"),
    INTERFACE_FLAPPING("Interface flapping"),
    OSPF_ADJACENCY_FAILURE("OSPF adjacency failure"),
    BGP_SESSION_FAILURE("BGP session failure"),
    DHCP_FAILURE("DHCP service failure"),
    TCP_CONNECTIVITY_FAILURE("TCP connectivity failure"),
    ROUTING_MISCONFIGURATION("Routing misconfiguration"),
    MTU_MISMATCH("MTU mismatch"),
    ACL_FAILURE("ACL-related connectivity failure"),
    ROUTING_LOOP("Routing loop"),
    MULTIPLE_FAULTS("Multiple simultaneous faults"),
    UNKNOWN("Unknown or unsupported fault");

    private final String description;

    FaultClass(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }

    public boolean supportedBySuite() {
        return switch (this) {
            case HEALTHY, LINK_FAILURE, ROUTER_UNAVAILABLE, PACKET_LOSS, HIGH_LATENCY, DNS_FAILURE, CONGESTION -> true;
            default -> false;
        };
    }
}
