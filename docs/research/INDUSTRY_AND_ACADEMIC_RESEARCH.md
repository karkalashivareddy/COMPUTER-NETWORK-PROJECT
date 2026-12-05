# Industry and Academic Research

## Purpose and research question

This note surveys the commercial and open-source landscape relevant to NetSentinel AI and separates established component capabilities from the integration claim the project intends to test.

> Does combining network logs, numerical telemetry and network topology improve fault classification and root cause localization compared with traditional logs-only fault diagnosis methods?

This is a **hypothesis to evaluate**, not a proven claim. Log parsing, telemetry, topology modelling and machine learning are each mature. The sources do **not** show that this combination improves fault classification or root-cause localization, and no head-to-head study of the exact pipeline was found.

## Commercial network intelligence and AIOps

### Cisco ThousandEyes

Cisco documents ThousandEyes as a network intelligence platform with synthetic tests, path visualisation, BGP and DNS monitoring, and correlated visibility "across network, application, routing and device layers." AI features include a Cisco AI Assistant, LLM event summaries and an MCP server for external AI clients.

It is a reference for **correlated multi-layer observability** and for linking application symptoms to network paths. It is closed and commercial; the public documentation does not disclose internal fault-classification models or reproducible benchmarks.

### Juniper/HPE Marvis

Marvis is an AI-enabled assistant within Juniper Mist and Juniper Routing Assurance. Marvis Actions "leverages the Mist AI to identify the root cause of issues" and can fix issues automatically ("self-driving mode") or recommend actions requiring user intervention ("driver-assist mode"). It covers wired, WAN and wireless domains and presents issues, devices and recommended actions in one dashboard.

This is the closest commercial analogue to topology-aware, explainable root-cause diagnosis. But it is product documentation, not independent evaluation: no confusion matrices, ablations or reproducible datasets show how much diagnosis depends on logs versus telemetry versus topology.

### Batfish

Batfish is an open-source configuration analysis tool, originally developed through Microsoft Research, UCLA and USC and now maintained under AWS stewardship. It is Apache 2.0 licensed and analyses configuration and control-plane behaviour before deployment, not runtime logs or telemetry.

It is relevant to the **topology and configuration ground-truth** side of NetSentinel AI, where it can validate intended reachability and routing policy. It does not classify live faults.

### Containerlab and FRRouting

Containerlab provides a CLI for container-based networking labs, supporting multiple network operating systems and FRR, with use cases including labs, testing/CI and telemetry validation.

FRRouting (FRR) is a free and open-source routing suite for Linux and Unix. Its site lists BGP, OSPF, IS-IS, PIM, LDP, BFD, Babel, policy-based routing and VRRP, with EIGRP and NHRP described as alpha. Together they support reproducible lab topologies with real routing stacks.

### Wireshark and TShark

Wireshark's `tshark` manual documents a protocol analyser that captures live traffic or reads pcap/pcapng files, supports display filters, and exports fields as text, JSON or Elasticsearch-compatible output. It can supply evidence such as retransmissions or DNS failures, but packet capture is not log-template mining or time-series telemetry.

## Academic and open-source building blocks

### OpenTelemetry and Prometheus

The OpenTelemetry Logs Data Model is stable and defines a vendor-neutral record with timestamp, trace/span identifiers, severity, body, resource, instrumentation scope and attributes. It gives the project a defensible way to normalise heterogeneous logs.

Prometheus is an open-source monitoring and alerting system built around time-series metrics and PromQL. It uses pull-based collection and joined the Cloud Native Computing Foundation in 2016 under the Apache 2.0 licence. It suits counters, utilisation, error rates and latency; it is not a log parser or topology database.

### Drain3 and LogHub

Drain3 is an online streaming log template miner with a fixed-depth parse tree, masking, persistence and inference mode; it credits the Drain paper at ICWS 2017. It is a practical baseline for converting log lines into event templates.

LogHub is a collection of system log datasets for AI-driven log analytics. Its repository lists datasets including HDFS, BGL, HPC, Thunderbird, Windows and Linux, and cites the ISSRE 2023 and Loghub-2.0 ISSTA 2024 papers. It states that the datasets are intended for research and academic use. LogHub is a candidate log source, but its datasets are not topology datasets and do not by themselves test the hypothesis.

### NetOpsBench

NetOpsBench describes itself as "a reproducible benchmark for agentic network troubleshooting" in AI infrastructure. Its site identifies version 0.2.0 (2026-08) and says it emulates live data-centre environments, injects controlled faults, and evaluates agents against scenario ground truth. Observability is listed as Pingmesh, BGP, Syslog, counters and Grafana, with an open SDK for custom agents and evaluators.

It is relevant because it combines topology, telemetry and logs in a controlled environment. The claims are the project's own; the material reviewed provides no independent peer-reviewed validation. It is a candidate platform, not proof that multimodal diagnosis beats logs-only diagnosis.

### NIKA

NIKA describes itself as "the agentic benchmark for live network operations." Its site reports 1,098 working-matrix cases across data-centre, campus, WAN, ISP, SDN, P4 and Kubernetes labs on Kathará and Containerlab, 75 fault types across nine domains, and MCP tools for host probes, Pingmesh, packet capture, routing CLIs and INT telemetry. It states that the project is MIT licensed and cites arXiv 2512.16381 and an NGNO workshop paper at ACM SIGCOMM '25.

NIKA is a strong reference for **fault-injection methodology and root-cause scoring**. Its figures are project-reported; a preprint and workshop paper are not independent replication.

### Storage, data and explainability

ClickHouse is a column-oriented SQL OLAP database management system, available as open source and as a cloud service, with asynchronous multi-master replication and role-based access control. It is a plausible store for high-volume logs and telemetry.

Neo4j's legal terms identify Community Edition as GPL v3 and list Graph Database Enterprise Edition among self-managed commercial offerings governed by the Neo4j Software Agreement. Exact commercial terms and pricing were not reviewed. Community Edition is a viable open-source graph store, subject to GPL obligations; Enterprise is a commercial dependency requiring separate review.

scikit-learn is a BSD-licensed Python machine-learning library built on NumPy, SciPy and matplotlib, offering classification, regression and clustering. XGBoost is an optimised distributed gradient-boosting library centred on parallel tree boosting. SHAP provides game-theoretic Shapley-value explanations, including Tree SHAP. These are established tools, not novel contributions.

## Standards relevant to the data model

The relevant standards are: RFC 5424 (syslog version 1, structured data, obsoletes RFC 3164) and RFC 5425 (TLS transport for syslog); RFC 7011 (IPFIX flow export); RFC 792 (ICMP); RFC 1034 and RFC 1035 (DNS concepts and specification); RFC 9293 (TCP, obsoletes RFC 793); RFC 2328 (OSPF version 2); RFC 4271 (BGP-4); and RFC 3411 (SNMP management architecture). All were checked at the RFC Editor.

## What the landscape establishes

**Established:** commercial platforms correlate multiple observability layers; open-source tools parse logs, store metrics, model topology, simulate routing and explain tree-based models; benchmarks exist for agentic troubleshooting.

**Not established:** that combining logs, telemetry and topology measurably beats logs-only diagnosis. Vendors publish no reproducible ablations, and the benchmarks reviewed target agent evaluation rather than isolating each modality's contribution. That is the gap NetSentinel AI proposes to test.

## Verification limits

- ThousandEyes product pages returned HTTP 403 or timed out; facts come from `docs.thousandeyes.com`.
- Juniper's datasheet timed out and redirected to an HPE PDF viewer; Marvis facts come from the HPE/Juniper Marvis Actions page.
- Exact Neo4j Enterprise terms were not reviewed; only the legal-terms index and the Community Edition GPL v3 statement were confirmed.
- NetOpsBench and NIKA figures are self-reported; no independent reproduction was performed.
- This was a targeted review, not a systematic literature review. Absence of a study here is not proof that none exists.
