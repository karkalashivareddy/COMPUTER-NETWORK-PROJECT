package ai.netsentinel.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SyslogParserTest {

    @Test
    void redactsSecretsBeforeStorage() {
        SyslogParser.Redacted redacted = SyslogParser.redact("username=admin password=SuperSecret123 community=public");

        assertThat(redacted.changed()).isTrue();
        assertThat(redacted.value()).doesNotContain("SuperSecret123").doesNotContain("public");
        assertThat(redacted.value()).contains("<REDACTED>");
    }

    @Test
    void leavesNonSecretMessagesUnchanged() {
        SyslogParser.Redacted redacted = SyslogParser.redact("GigabitEthernet0/1 changed state to down");

        assertThat(redacted.changed()).isFalse();
        assertThat(redacted.value()).isEqualTo("GigabitEthernet0/1 changed state to down");
    }

    @Test
    void templateReplacesVolatileValues() {
        String template = SyslogParser.template("2026-04-04 host 10.0.0.1 interface Gi0/1 down after 5 seconds");

        assertThat(template).contains("<IP>").contains("<NUM>").doesNotContain("10.0.0.1");
    }
}
