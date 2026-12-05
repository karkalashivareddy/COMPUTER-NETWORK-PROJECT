package ai.netsentinel.backend.copilot;

import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/v1/copilot")
public class CopilotController {

    private final CopilotService copilot;

    public CopilotController(CopilotService copilot) {
        this.copilot = copilot;
    }

    @PostMapping("/ask")
    Map<String, Object> ask(@Valid @RequestBody AskRequest request) {
        return copilot.ask(request.question(), request.incidentId());
    }

    public record AskRequest(@NotBlank @Size(max = 500) String question,
            @Size(max = 120) String incidentId) {
    }
}
