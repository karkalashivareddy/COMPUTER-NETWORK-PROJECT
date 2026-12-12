package ai.netsentinel.backend.topology;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

class TopologyConfigurationAccessTest {

    @Test
    void configurationSnapshotReadsRedactContentAndReportRedaction() {
        TopologyDtos.ConfigurationView changed = TopologyRepository.configurationView("cfg-1", "v1",
                Instant.parse("2026-12-11T00:00:00Z"), "username admin\npassword: clear-text\n", false, "sha");

        assertThat(changed.content()).contains("password=<REDACTED>").doesNotContain("clear-text");
        assertThat(changed.redacted()).isTrue();

        TopologyDtos.ConfigurationView alreadySafe = TopologyRepository.configurationView("cfg-2", "v2",
                Instant.parse("2026-12-11T00:00:00Z"), "hostname edge-1", false, "sha2");
        assertThat(alreadySafe.content()).isEqualTo("hostname edge-1");
        assertThat(alreadySafe.redacted()).isFalse();

        TopologyDtos.ConfigurationView previouslyRedacted = TopologyRepository.configurationView("cfg-3", "v3",
                Instant.parse("2026-12-11T00:00:00Z"), "hostname edge-1", true, "sha3");
        assertThat(previouslyRedacted.redacted()).isTrue();
    }

    @Test
    void allConfigurationReadEndpointsRequireOperationalOrAnalysisRole() throws Exception {
        List<Method> methods = List.of(
                TopologyController.class.getDeclaredMethod("device", String.class),
                TopologyController.class.getDeclaredMethod("configurations", String.class),
                TopologyController.class.getDeclaredMethod("configuration", String.class),
                TopologyController.class.getDeclaredMethod("diff", String.class, String.class));

        for (Method method : methods) {
            assertThat(method.getAnnotation(PreAuthorize.class)).isNotNull();
            assertThat(method.getAnnotation(PreAuthorize.class).value())
                    .isEqualTo("hasAnyRole('ADMIN','OPERATOR','ANALYST')");
        }
    }
}
