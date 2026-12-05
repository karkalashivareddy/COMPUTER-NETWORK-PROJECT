package ai.netsentinel.backend.diagnosis;

import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ai.netsentinel.backend.ml.MlClient;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/diagnoses")
@Validated
public class DiagnosisController {

    private final DiagnosisService diagnosis;
    private final MlClient ml;

    public DiagnosisController(DiagnosisService diagnosis, MlClient ml) {
        this.diagnosis = diagnosis;
        this.ml = ml;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    DiagnosisDtos.DiagnosisResponse diagnose(@Valid @RequestBody DiagnosisDtos.DiagnosisRequest request) {
        return diagnosis.diagnose(request);
    }

    @GetMapping("/model-status")
    Map<String, Object> modelStatus() {
        boolean ready;
        try {
            ready = ml.isReady();
        } catch (RuntimeException ex) {
            ready = false;
        }
        return Map.of("mlReady", ready, "service", "netsentinel-ml-service",
                "semantics", "If false, diagnoses run rule-only and are marked DEGRADED. No ML result is fabricated.",
                "health", ml.health());
    }
}
