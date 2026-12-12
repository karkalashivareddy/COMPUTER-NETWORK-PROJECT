package ai.netsentinel.backend.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

class EventStreamServiceTest {

    @Test
    void replayPlanPreservesSequenceOrderForEventsAfterLastEventId() {
        List<EventStreamService.RealtimeEvent> retained = List.of(
                event(2), event(4), event(3));

        EventStreamService.ReplayPlan plan = EventStreamService.replayPlan(retained, 1, 4);

        assertThat(plan.resyncReason()).isNull();
        assertThat(plan.events()).extracting(EventStreamService.RealtimeEvent::sequence)
                .containsExactly(2L, 3L, 4L);
    }

    @Test
    void replayPlanRequestsResyncInsteadOfSendingEventsAfterCursorAdvance() {
        List<EventStreamService.RealtimeEvent> retained = new ArrayList<>(LongStream.rangeClosed(6, 505)
                .mapToObj(EventStreamServiceTest::event).toList());

        EventStreamService.ReplayPlan plan = EventStreamService.replayPlan(retained, 1, 505);

        assertThat(plan.resyncReason()).isEqualTo("REPLAY_GAP");
        assertThat(plan.events()).isEmpty();
    }

    @Test
    void oversizedReplayRequestsAuthoritativeRefetchAndDoesNotReturnPartialHistory() {
        List<EventStreamService.RealtimeEvent> retained = new ArrayList<>(LongStream.rangeClosed(6, 505)
                .mapToObj(EventStreamServiceTest::event).toList());

        EventStreamService.ReplayPlan plan = EventStreamService.replayPlan(retained, 5, 505);

        assertThat(plan.resyncReason()).isEqualTo("REPLAY_BACKLOG");
        assertThat(plan.events()).isEmpty();
    }

    private static EventStreamService.RealtimeEvent event(long sequence) {
        return new EventStreamService.RealtimeEvent(sequence, "event", Instant.EPOCH, "payload");
    }
}
