# Dataset Schemas

- `predict_request.schema.json` - JSON schema for ML prediction request payload.
- Generated episode dataset columns (see manifest): `episode_id, fault_class, seed, split, log_text` + numeric telemetry features.
- Forbidden model inputs: `fault_class,label,ground_truth,scenario_id,episode_id,filename,file_path,split`.
