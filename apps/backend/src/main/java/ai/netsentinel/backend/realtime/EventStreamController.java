package ai.netsentinel.backend.realtime;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
public class EventStreamController {

    private final EventStreamService stream;

    public EventStreamController(EventStreamService stream) {
        this.stream = stream;
    }

    @GetMapping("/stream")
    SseEmitter stream(@RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
        return stream.subscribe(lastEventId);
    }

    @GetMapping("/stream/status")
    java.util.Map<String, Object> status() {
        return java.util.Map.of("activeClients", stream.activeClients(),
                "boundedReplay", 500,
                "heartbeatSeconds", 20,
                "transport", "text/event-stream",
                "note", "Active clients only. Connection status must be shown by the client.");
    }
}
