package ai.netsentinel.backend.realtime;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.ObjectMapper;

@Service
public class EventStreamService {

    private static final Logger log = LoggerFactory.getLogger(EventStreamService.class);
    private static final int MAX_QUEUE = 200;
    private static final int REPLAY_WINDOW = 500;
    private static final int MAX_CLIENTS = 200;

    private final ObjectMapper objectMapper;
    private final AtomicLong sequence = new AtomicLong();
    private final Deque<RealtimeEvent> recent = new ConcurrentLinkedDeque<>();
    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final Object sequenceLock = new Object();

    public EventStreamService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public SseEmitter subscribe(String lastEventId) {
        String clientId = java.util.UUID.randomUUID().toString();
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        Client client = new Client(clientId, emitter);
        synchronized (sequenceLock) {
            if (clients.size() >= MAX_CLIENTS) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "The event stream has reached its connection limit.");
            }
            // Register and enqueue replay under the same lock used by publish(). This prevents a
            // newly published event from being queued ahead of an older replay event.
            enqueueReplay(client, lastEventId);
            clients.put(clientId, client);
        }
        emitter.onCompletion(() -> remove(clientId, "completed"));
        emitter.onTimeout(() -> {
            client.close("timeout");
            remove(clientId, "timeout");
        });
        emitter.onError(ex -> {
            client.close("error");
            remove(clientId, "error:" + ex.getClass().getSimpleName());
        });

        try {
            emitter.send(SseEmitter.event().name("connected")
                    .data(objectMapper.writeValueAsString(Map.of(
                            "clientId", clientId,
                            "serverTime", Instant.now(),
                            "heartbeatSeconds", 20,
                            "replayWindow", REPLAY_WINDOW,
                            "note", "Authenticated SSE. Sequence replay is bounded."))));
        } catch (IOException ex) {
            emitter.completeWithError(ex);
            return emitter;
        }
        Thread.ofVirtual().name("sse-" + clientId).start(() -> drain(client));
        log.info("SSE client {} connected (active={})", clientId, clients.size());
        return emitter;
    }

    public void publish(String type, Object payload) {
        synchronized (sequenceLock) {
            RealtimeEvent event = new RealtimeEvent(sequence.incrementAndGet(), type, Instant.now(), payload);
            recent.addLast(event);
            while (recent.size() > REPLAY_WINDOW) {
                recent.pollFirst();
            }
            String json;
            try {
                json = objectMapper.writeValueAsString(event);
            } catch (RuntimeException ex) {
                log.warn("Unable to serialise SSE event {}: {}", type, ex.getMessage());
                return;
            }
            Outbound outbound = new Outbound(String.valueOf(event.sequence()), type, json, false);
            clients.values().forEach(client -> {
                if (!client.offer(outbound)) {
                    log.warn("SSE client {} exceeded bounded queue; disconnecting", client.id);
                    client.emitter.complete();
                    remove(client.id, "slow-client");
                }
            });
        }
    }

    @Scheduled(fixedRate = 20_000)
    void heartbeat() {
        Outbound heartbeat = new Outbound(null, "heartbeat",
                "{\"serverTime\":\"" + Instant.now() + "\",\"type\":\"heartbeat\"}", false);
        clients.values().forEach(client -> {
            if (!client.offer(heartbeat)) {
                client.emitter.complete();
                remove(client.id, "slow-heartbeat");
            }
        });
    }

    public int activeClients() {
        return clients.size();
    }

    private void enqueueReplay(Client client, String lastEventId) {
        if (lastEventId == null || lastEventId.isBlank()) {
            return;
        }
        long last;
        try {
            last = Long.parseLong(lastEventId.trim());
        } catch (NumberFormatException ex) {
            enqueueResync(client, "INVALID_LAST_EVENT_ID");
            return;
        }
        long latest = sequence.get();
        if (last < 0 || last > latest) {
            enqueueResync(client, last > latest ? "SERVER_RESTARTED" : "INVALID_LAST_EVENT_ID");
            return;
        }
        ReplayPlan plan = replayPlan(new ArrayList<>(recent), last, latest);
        if (plan.resyncReason() != null) {
            enqueueResync(client, plan.resyncReason());
        }
        for (RealtimeEvent event : plan.events()) {
            try {
                client.offer(new Outbound(String.valueOf(event.sequence()), event.type(),
                        objectMapper.writeValueAsString(event), false));
            } catch (RuntimeException ex) {
                log.debug("Skipping unreadable replay event: {}", ex.getMessage());
            }
        }
    }

    static ReplayPlan replayPlan(List<RealtimeEvent> available, long last, long latest) {
        List<RealtimeEvent> replay = available.stream()
                .filter(event -> event.sequence() > last)
                .sorted(java.util.Comparator.comparingLong(RealtimeEvent::sequence))
                .toList();
        long oldestAvailable = available.isEmpty() ? latest + 1
                : available.stream().mapToLong(RealtimeEvent::sequence).min().orElse(latest + 1);
        boolean gap = last < oldestAvailable - 1;
        boolean backlog = replay.size() >= MAX_QUEUE;
        String resyncReason = gap ? "REPLAY_GAP" : (backlog ? "REPLAY_BACKLOG" : null);
        if (resyncReason != null) {
            // A resync marker advances the client's cursor to latestSequence. Sending older replay
            // events after that marker would move Last-Event-ID backwards and create duplicates.
            return new ReplayPlan(resyncReason, List.of());
        }
        return new ReplayPlan(null, replay);
    }

    record ReplayPlan(String resyncReason, List<RealtimeEvent> events) {
    }

    private void enqueueResync(Client client, String reason) {
        long latest = sequence.get();
        try {
            client.offer(new Outbound(String.valueOf(latest), "stream.resync",
                    objectMapper.writeValueAsString(Map.of("reason", reason,
                            "latestSequence", latest, "refetchRequired", true)), false));
        } catch (RuntimeException ex) {
            log.debug("Unable to serialize SSE resync event: {}", ex.getMessage());
        }
    }

    private void drain(Client client) {
        try {
            while (!client.closed && !Thread.currentThread().isInterrupted()) {
                Outbound outbound = client.queue.take();
                if (outbound.poison()) {
                    break;
                }
                SseEmitter.SseEventBuilder builder = SseEmitter.event().name(outbound.event())
                        .data(outbound.json()).reconnectTime(3_000);
                if (outbound.id() != null) {
                    builder.id(outbound.id());
                }
                client.emitter.send(builder);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            if (!client.closed) {
                log.debug("SSE client {} send ended: {}", client.id, ex.getMessage());
            }
        } finally {
            client.close("drain-ended");
            remove(client.id, "drain-ended");
        }
    }

    private void remove(String clientId, String reason) {
        Client removed = clients.remove(clientId);
        if (removed != null) {
            removed.close(reason);
            try {
                removed.emitter.complete();
            } catch (RuntimeException ignored) {
                // already complete
            }
            log.info("SSE client {} removed ({}), active={}", clientId, reason, clients.size());
        }
    }

    public record RealtimeEvent(long sequence, String type, Instant occurredAt, Object payload) {
    }

    private record Outbound(String id, String event, String json, boolean poison) {
        static final Outbound POISON = new Outbound(null, "poison", "{}", true);
    }

    private static final class Client {
        final String id;
        final SseEmitter emitter;
        final BlockingQueue<Outbound> queue = new LinkedBlockingQueue<>(MAX_QUEUE);
        volatile boolean closed;

        Client(String id, SseEmitter emitter) {
            this.id = id;
            this.emitter = emitter;
        }

        boolean offer(Outbound outbound) {
            if (closed) {
                return false;
            }
            return queue.offer(outbound);
        }

        void close(String reason) {
            if (!closed) {
                closed = true;
                queue.clear();
                queue.offer(Outbound.POISON);
            }
        }
    }
}
