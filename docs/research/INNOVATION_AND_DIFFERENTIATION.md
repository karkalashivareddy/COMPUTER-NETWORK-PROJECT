# Innovation and Differentiation

## The distinction that matters

Most technologies available to NetSentinel AI are mature: log template mining, time-series monitoring, graph storage, gradient-boosted classification and Shapley-value explanation all have established implementations. The project should not claim novelty for using Drain3, Prometheus, Neo4j, XGBoost or SHAP in isolation.

The proposed contribution is an **integration hypothesis**: a pipeline jointly using logs, numerical telemetry and topology should classify faults more accurately and localise root causes more precisely than a logs-only pipeline. That must be tested against a logs-only baseline using the same data, labels, time windows and protocol.

> Does combining network logs, numerical telemetry and network topology improve fault classification and root cause localization compared with traditional logs-only fault diagnosis methods?

This is a hypothesis to evaluate, not a result to assert.

## Component capabilities versus integration contribution

| Component | Established capability | Not established |
|---|---|---|
| Logs, OpenTelemetry and Drain3 | Standard records and streaming templates | That logs alone suffice for localisation |
| Prometheus and counters | Numerical series | That metrics identify the causal device or link |
| Batfish, topology and Neo4j | Configuration analysis and graph traversal | That graphs improve diagnosis without a tested model |
| XGBoost, scikit-learn and SHAP | Classification and attribution | That fusion beats logs-only or explanations are causal |
| Containerlab and FRR | Reproducible labs | That lab results generalise to production |

The differentiation is not any single row. It is the **joint feature representation and evaluation design**: aligned log events, telemetry and topology context at the same incident time, with an ablation that removes each modality.

## Proposed points of differentiation

### 1. Multimodal evidence fusion

A logs-only classifier sees "interface down" or "BGP session reset" but may not know whether the interface is on a critical path, whether error counters were rising, or whether an alternate path exists. Telemetry sees anomalies without the semantic reason. Topology knows what *could* be affected, not what *is* failing.

Fusion is hypothesised to improve classification and localisation. Minimum credible evidence is a controlled ablation: logs only; logs + telemetry; logs + topology; logs + telemetry + topology. All configurations need the same split, labels and model family. Reporting only the best fused result would not support the claim.

### 2. Topology-aware localisation

Classification answers "what kind of fault is this?" Localisation answers "where is the originating fault?" A topology graph can constrain candidates to upstream devices and links, a plausible mechanism for improvement. Neo4j Community Edition is a reasonable open-source graph store, subject to GPL obligations.

The claim should be limited to **localisation under a defined topology model**. Stale or incomplete topology can mislead the graph constraint, so it should be an explicit evaluation slice.

### 3. Explainability tied to evidence

SHAP explains output in feature space. Operational trust needs more: the explanation should point to the specific log templates, telemetry series and topology elements behind the verdict. The design goal is an evidence-linked explanation, not global feature importance alone.

This becomes a research contribution only if evidence-linked explanations improve operator task performance or trust calibration versus a black-box baseline.

### 4. Reproducible fault injection

Containerlab and FRR enable repeatable topologies and controlled faults. NetOpsBench and NIKA show that the community values reproducible troubleshooting evaluation with ground-truth fault locations and root-cause scoring. NetSentinel AI can adopt fixed scenarios, declared fault locations, observation windows and a published scoring rule. The differentiation is methodological rigour, not the lab itself.

## What would not be novel

"We use machine learning for network fault diagnosis," "we use logs plus metrics," "we visualise topology," "we use SHAP," and "we built a Containerlab lab" are enabling choices, not contributions. Supervised telemetry classification, combined monitoring, graph visualisation, SHAP and Containerlab all pre-date this project.

## Falsifiable evaluation criteria

The hypothesis is supported only if a preregistered or clearly specified experiment shows:

1. **Classification gain:** the fused model improves macro-averaged precision, recall or F1 over logs-only by a margin stable across seeds and incident types.
2. **Localisation gain:** top-1 and top-k root-cause accuracy improve over logs-only under the same candidate set.
3. **Ablation specificity:** removing telemetry or topology causes measurable degradation, showing the gain is not a capacity artefact.
4. **Robustness:** the gain survives missing logs, missing metrics, stale topology and class imbalance, or failure modes are explicitly characterised.
5. **Explanation utility:** evidence-linked explanations are evaluated with a defined operator task, not merely asserted to be interpretable.

If fusion does not beat logs-only, or the gain disappears under fair ablation, the hypothesis is unsupported. That outcome is still useful and should be reported.

## Risks and limitations

- **Label and topology quality:** ticket-derived labels may be noisy, and lab topologies may not represent production policy or middleboxes.
- **Data leakage:** post-incident logs, metrics or topology can leak the answer; time alignment must be strict.
- **Benchmark mismatch and generalisation:** LogHub is a log dataset, while NetOpsBench and NIKA target agentic troubleshooting. Neither is automatically valid for this classifier, their figures are project-reported, and Containerlab/FRR results may not transfer to production.
- **Commercial opacity:** ThousandEyes and Marvis correlate multiple layers, but their methods and ablations are not public; they are design references, not evidence.

## Positioning statement

NetSentinel AI's defensible claim is not that it uses logs, metrics, topology or explainable ML. It is that it **tests, with ablations and reproducible scenarios, whether combining those sources improves fault classification and root-cause localisation over a logs-only baseline**. Until that test is reported, the integration advantage remains a hypothesis.
