package ai.netsentinel.backend.system;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    private final SystemService system;

    public SystemController(SystemService system) {
        this.system = system;
    }

    @GetMapping("/health")
    Map<String, Object> health() {
        return system.health();
    }

    @GetMapping("/overview")
    Map<String, Object> overview() {
        return system.overview();
    }
}
