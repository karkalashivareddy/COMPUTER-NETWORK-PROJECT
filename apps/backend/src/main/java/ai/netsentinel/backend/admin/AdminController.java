package ai.netsentinel.backend.admin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ai.netsentinel.backend.audit.AuditService;
import ai.netsentinel.backend.common.Exceptions.ConflictException;
import ai.netsentinel.backend.domain.RoleName;
import ai.netsentinel.backend.graph.UserGraphRepository;
import ai.netsentinel.backend.report.ReportService;
import ai.netsentinel.backend.system.SystemService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AuditService audit;
    private final UserGraphRepository users;
    private final SystemService system;
    private final ReportService reports;

    public AdminController(AuditService audit, UserGraphRepository users, SystemService system, ReportService reports) {
        this.audit = audit;
        this.users = users;
        this.system = system;
        this.reports = reports;
    }

    @GetMapping("/audit")
    List<Map<String, Object>> audit(@RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit) {
        return audit.recent(limit);
    }

    @GetMapping("/users")
    List<UserGraphRepository.UserView> users() {
        return users.listUsers();
    }

    @PostMapping("/users")
    ResponseEntity<Map<String, Object>> createUser(@Valid @RequestBody CreateUserRequest request) {
        Set<String> roles = request.roles() == null || request.roles().isEmpty()
                ? Set.of(RoleName.VIEWER.name())
                : request.roles().stream().map(r -> r.toUpperCase(Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
        for (String role : roles) {
            try {
                RoleName.valueOf(role);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unknown role: " + role);
            }
        }
        String id = "user-" + UUID.randomUUID();
        if (!users.createUserIfAbsent(id, request.email(), request.displayName(), request.password(), roles.toArray(String[]::new))) {
            throw new ConflictException("An account with that email already exists.");
        }
        audit.record("USER_PROVISIONED", "User", id, "SUCCESS",
                Map.of("email", request.email(), "roles", roles));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", id, "email", request.email(), "displayName", request.displayName(), "roles", roles));
    }

    @GetMapping("/lab/status")
    Map<String, Object> labStatus() {
        return Map.of("health", system.health().get("lab"),
                "experiments", reports.experiments(),
                "semantics", "Live lab execution is only claimed when a real Containerlab run has produced LIVE evidence.");
    }

    public record CreateUserRequest(
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(min = 12, max = 200) String password,
            List<String> roles) {
    }
}
