package ai.netsentinel.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import ai.netsentinel.backend.common.PageResponse;
import ai.netsentinel.backend.config.AppProperties;
import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;

class TelemetryPaginationTest {

    @Test
    void controllerReturnsRequestedZeroBasedPageAndFilteredTotal() {
        TelemetryService telemetry = mock(TelemetryService.class);
        TelemetryRepository repository = mock(TelemetryRepository.class);
        TelemetryController controller = new TelemetryController(telemetry, repository);
        List<Map<String, Object>> rows = List.of(Map.of("eventId", "evt-11"));
        when(telemetry.search(any())).thenReturn(rows);
        when(repository.countEvents(any())).thenReturn(23L);

        PageResponse<Map<String, Object>> response = controller.events("dev-r1", "eth1", Severity.ERROR,
                EventCategory.ROUTING, "OSPF_ADJACENCY", Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-02T00:00:00Z"), "neighbor down", OperatingMode.REPLAY, null, 10, 2);

        assertThat(response.items()).isEqualTo(rows);
        assertThat(response.total()).isEqualTo(23L);
        assertThat(response.page()).isEqualTo(2);
        assertThat(response.size()).isEqualTo(10);
        ArgumentCaptor<TelemetryRepository.EventFilters> filters = ArgumentCaptor.forClass(
                TelemetryRepository.EventFilters.class);
        verify(telemetry).search(filters.capture());
        assertThat(filters.getValue().page()).isEqualTo(2);
        assertThat(filters.getValue().limit()).isEqualTo(10);
        assertThat(filters.getValue().deviceId()).isEqualTo("dev-r1");
        assertThat(filters.getValue().mode()).isEqualTo(OperatingMode.REPLAY);
        verify(repository).countEvents(filters.getValue());
    }

    @Test
    void controllerRejectsOutOfRangePageAndLimit() {
        TelemetryController controller = new TelemetryController(mock(TelemetryService.class),
                mock(TelemetryRepository.class));

        assertThatThrownBy(() -> controller.events(null, null, null, null, null, null, null, null, null, null, 10, -1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("page");
        assertThatThrownBy(() -> controller.events(null, null, null, null, null, null, null, null, null, null,
                10, 100_001))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("page");
        assertThatThrownBy(() -> controller.events(null, null, null, null, null, null, null, null, null, null,
                1000, 1001))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too deep");
        assertThatThrownBy(() -> controller.events(null, null, null, null, null, null, null, null, null, null, 0, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit");
        assertThatThrownBy(() -> controller.events(null, null, null, null, null, null, null, null, null, null,
                1001, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit");
    }

    @Test
    void controllerRejectsInvalidFiltersAndUnboundedWindows() {
        TelemetryController controller = new TelemetryController(mock(TelemetryService.class),
                mock(TelemetryRepository.class));
        Instant now = Instant.parse("2026-12-11T00:00:00Z");

        assertThatThrownBy(() -> controller.events("x".repeat(121), null, null, null, null,
                null, null, null, null, null, 10, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("deviceId");
        assertThatThrownBy(() -> controller.events(null, null, null, null, null,
                now, now.minusSeconds(1), null, null, null, 10, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("since");
        assertThatThrownBy(() -> controller.events(null, null, null, null, null,
                now.minus(Duration.ofDays(91)), now, null, null, null, 10, 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("90 days");
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void repositoryUsesStableTieBreakAndBoundedLimitOffset() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        TelemetryRepository repository = new TelemetryRepository(jdbc, mock(SyslogParser.class), properties());
        TelemetryRepository.EventFilters filters = new TelemetryRepository.EventFilters(null, null, null, null,
                null, null, null, null, 10, null, null, 3);
        doReturn(List.of()).when(jdbc).query(anyString(), any(RowMapper.class), any(), any());

        repository.searchEvents(filters);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), eq(10), eq(30L));
        assertThat(sql.getValue()).contains("ORDER BY observed_at DESC, event_id DESC LIMIT ? OFFSET ?");
    }

    private static AppProperties properties() {
        return new AppProperties("jdbc:clickhouse://localhost:8123/netsentinel", "netsentinel", "test-secret",
                "http://localhost:18000", false, "", "http://localhost:15180", false,
                Duration.ofHours(8), 500, 1000, 90);
    }
}
