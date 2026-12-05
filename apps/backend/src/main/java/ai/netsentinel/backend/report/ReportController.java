package ai.netsentinel.backend.report;

import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/overview")
    Map<String, Object> overview() {
        return reports.overview();
    }

    @GetMapping("/incidents/{id}")
    Map<String, Object> incident(@PathVariable String id) {
        return reports.incidentReport(id);
    }

    @GetMapping("/experiments")
    Map<String, Object> experiments() {
        return reports.experiments();
    }

    @GetMapping("/models")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR','ANALYST')")
    Map<String, Object> models() {
        return reports.modelStatus();
    }
}
