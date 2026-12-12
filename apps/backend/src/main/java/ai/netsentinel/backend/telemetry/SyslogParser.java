package ai.netsentinel.backend.telemetry;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

import ai.netsentinel.backend.domain.EventCategory;
import ai.netsentinel.backend.domain.OperatingMode;
import ai.netsentinel.backend.domain.Severity;

@Component
public class SyslogParser {

    public static final int SCHEMA_VERSION = 1;
    public static final String PARSER_VERSION = "syslog-parser-v1";

    private static final Pattern RFC5424 = Pattern.compile(
            "^<(\\d{1,3})>(\\d+)\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)\\s+(.*)$",
            Pattern.DOTALL);
    private static final Pattern BSD = Pattern.compile(
            "^<(\\d{1,3})>([A-Z][a-z]{2}\\s+\\d{1,2}\\s+\\d{2}:\\d{2}:\\d{2})\\s+(\\S+)\\s+([^:]+):\\s?(.*)$",
            Pattern.DOTALL);
    private static final Pattern LINK_STATE = Pattern.compile(
            "(?i)(?:interface\\s+)?([a-z]+[\\d][\\w./:-]*)\\s*(?:,)?\\s*(?:changed state to|state changed to|is|state is|changed to)\\s+(down|up)");
    private static final Pattern OSPF_STATE = Pattern.compile(
            "(?i)(?:neighbor|nbr)\\s+([0-9a-f:.]+).*?(?:state|adjacency).*?(?:changed|is|to)\\s+(full|down|init|2-way|exstart|exchange|loading)");
    private static final Pattern BGP_STATE = Pattern.compile(
            "(?i)(?:neighbor|peer)\\s+([0-9a-f:.]+).*?(?:state|session).*?(?:changed|is|to)\\s+(established|idle|active|connect|opensent|openconfirm)");
    private static final Pattern IPV4 = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(password|passwd|community|secret|token|api[_-]?key|authorization)\\s*[:=]\\s*([^\\s,;]+)");
    private static final Pattern NUMBER = Pattern.compile("\\b\\d+(?:\\.\\d+)?\\b");

    private final ObjectMapper objectMapper;

    public SyslogParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public NormalizedEvent parse(IngestionRequest.EventInput input, String sourceModeProvenance,
            OperatingMode defaultMode, String defaultExperimentId) {
        Instant observedAt = input.observedAt() == null ? Instant.now() : input.observedAt();
        String raw = input.rawMessage();
        String message = input.message();
        String host = input.deviceId();
        Severity severity = input.severity() == null ? Severity.INFO : input.severity();
        String facility = input.facility();
        String protocol = input.protocol();
        EventCategory category = input.category();
        String eventType = input.eventType();
        boolean redaction = false;

        if (raw != null && !raw.isBlank()) {
            Parsed parsed = parseSyslog(raw, observedAt);
            if (parsed != null) {
                message = message == null || message.isBlank() ? parsed.message : message;
                host = host == null || host.isBlank() ? parsed.host : host;
                observedAt = input.observedAt() == null ? parsed.timestamp : observedAt;
                severity = input.severity() == null ? parsed.severity : severity;
                facility = facility == null ? parsed.facility : facility;
            }
        }
        if (message == null || message.isBlank()) {
            message = raw;
        }
        if (message == null) {
            message = "(empty event)";
        }

        String detected = detectEventType(message);
        if (eventType == null || eventType.isBlank()) {
            eventType = detected;
        }
        if (category == null) {
            category = categoryFor(eventType, message);
        }
        if (protocol == null || protocol.isBlank()) {
            protocol = protocolFor(category, message);
        }
        // A collector/source identity is not a device identity. Keep an absent
        // device unknown instead of copying the source id into the device field.
        String deviceId = host == null || host.isBlank() ? "" : host;
        String interfaceId = input.interfaceId();
        if (interfaceId == null || interfaceId.isBlank()) {
            Matcher link = LINK_STATE.matcher(message);
            if (link.find()) {
                interfaceId = link.group(1).toLowerCase(Locale.ROOT);
            }
        }

        Redacted redacted = redact(raw == null ? message : raw);
        redaction = redacted.changed;
        String safeMessage = redact(message).value;
        String safeRaw = raw == null ? null : redacted.value;

        Map<String, Object> attributes = new LinkedHashMap<>();
        if (input.attributes() != null) {
            input.attributes().entrySet().stream().limit(40)
                    .forEach(e -> attributes.put(e.getKey(), e.getValue()));
        }
        attributes.put("parserVersion", PARSER_VERSION);
        if (interfaceId != null) {
            attributes.put("interface", interfaceId);
        }
        if (input.priority() != null) {
            attributes.put("priority", input.priority());
        }
        Matcher neighbor = OSPF_STATE.matcher(message);
        if (neighbor.find()) {
            attributes.put("neighbor", neighbor.group(1));
            attributes.put("neighborState", neighbor.group(2).toLowerCase(Locale.ROOT));
        }
        Matcher bgp = BGP_STATE.matcher(message);
        if (bgp.find()) {
            attributes.put("neighbor", bgp.group(1));
            attributes.put("neighborState", bgp.group(2).toLowerCase(Locale.ROOT));
        }

        String template = template(message);
        String correlationId = input.correlationId() == null || input.correlationId().isBlank()
                ? "corr-" + UUID.randomUUID()
                : input.correlationId();
        if (defaultMode == null) {
            throw new IllegalArgumentException("Telemetry mode must be explicitly validated before parsing.");
        }
        OperatingMode mode = defaultMode;
        String provenance = sourceModeProvenance == null || sourceModeProvenance.isBlank() ? mode.name() : sourceModeProvenance;
        String experimentId = defaultExperimentId == null ? "" : defaultExperimentId;
        String eventId = input.eventId() == null || input.eventId().isBlank()
                ? stableEventId(input, deviceId, interfaceId, category, protocol, severity, eventType, safeMessage,
                        template, attributes, mode, provenance, experimentId)
                : input.eventId();

        return new NormalizedEvent(eventId, input.sourceId(), deviceId, interfaceId == null ? "" : interfaceId,
                observedAt, Instant.now(), category, protocol, severity, eventType, truncate(safeMessage, 4096),
                template, attributes, SCHEMA_VERSION, correlationId, experimentId, provenance, mode,
                "raw:" + eventId, safeRaw, facility, redaction);
    }

    private String stableEventId(IngestionRequest.EventInput input, String deviceId, String interfaceId,
            EventCategory category, String protocol, Severity severity, String eventType, String message,
            String template, Map<String, Object> attributes, OperatingMode mode, String provenance,
            String experimentId) {
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("sourceId", input.sourceId());
        identity.put("deviceId", deviceId);
        identity.put("interfaceId", interfaceId == null ? "" : interfaceId);
        identity.put("inputObservedAt", input.observedAt());
        identity.put("category", category.name());
        identity.put("protocol", protocol);
        identity.put("severity", severity.name());
        identity.put("eventType", eventType);
        identity.put("message", message);
        identity.put("inputMessage", input.message());
        identity.put("template", template);
        identity.put("attributes", canonicalValue(attributes));
        identity.put("correlationId", input.correlationId());
        identity.put("experimentId", experimentId);
        identity.put("provenance", provenance);
        identity.put("mode", mode.name());
        identity.put("inputRawMessage", input.rawMessage());
        identity.put("facility", input.facility());
        identity.put("priority", input.priority());

        byte[] serialized;
        try {
            serialized = objectMapper.writeValueAsBytes(identity);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Could not serialize the normalized event identity.", ex);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(serialized);
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(Character.forDigit((value >>> 4) & 0x0f, 16));
                hex.append(Character.forDigit(value & 0x0f, 16));
            }
            return "sha256:" + hex;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable.", ex);
        }
    }

    private static Object canonicalValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, nested) -> sorted.put(String.valueOf(key), canonicalValue(nested)));
            return sorted;
        }
        if (value instanceof java.util.List<?> list) {
            return list.stream().map(SyslogParser::canonicalValue).toList();
        }
        return value;
    }

    private Parsed parseSyslog(String raw, Instant fallbackTime) {
        Matcher rfc = RFC5424.matcher(raw);
        if (rfc.matches()) {
            int priority = safePriority(rfc.group(1));
            Instant timestamp = parseTimestamp(rfc.group(3), fallbackTime);
            String host = rfc.group(4);
            String message = rfc.group(8);
            if (message.startsWith("- ") || message.equals("-")) {
                message = "syslog event";
            }
            return new Parsed(host, timestamp, severityFor(priority), facilityFor(priority), message);
        }
        Matcher bsd = BSD.matcher(raw);
        if (bsd.matches()) {
            int priority = safePriority(bsd.group(1));
            return new Parsed(bsd.group(3), parseBsdTime(bsd.group(2), fallbackTime),
                    severityFor(priority), facilityFor(priority), bsd.group(5));
        }
        Pattern barePriority = Pattern.compile("^<(\\d{1,3})>(.*)$", Pattern.DOTALL);
        Matcher bare = barePriority.matcher(raw);
        if (bare.matches()) {
            int priority = safePriority(bare.group(1));
            return new Parsed(null, fallbackTime, severityFor(priority), facilityFor(priority), bare.group(2));
        }
        return null;
    }

    public String detectEventType(String message) {
        if (message == null) {
            return "UNKNOWN";
        }
        String m = message.toLowerCase(Locale.ROOT);
        if (LINK_STATE.matcher(message).find()) {
            Matcher matcher = LINK_STATE.matcher(message);
            if (matcher.find() && "down".equalsIgnoreCase(matcher.group(2))) {
                return "LINK_DOWN";
            }
            return "LINK_UP";
        }
        if (m.contains("ospf") && (m.contains("down") || m.contains("full") || m.contains("adjacency"))) {
            return m.contains("down") || m.contains("lost") ? "OSPF_NEIGHBOR_DOWN" : "OSPF_NEIGHBOR_UP";
        }
        if (m.contains("bgp") && (m.contains("down") || m.contains("idle") || m.contains("established"))) {
            return m.contains("established") ? "BGP_NEIGHBOR_UP" : "BGP_NEIGHBOR_DOWN";
        }
        if (m.contains("dns") && (m.contains("fail") || m.contains("timeout") || m.contains("servfail"))) {
            return "DNS_RESOLUTION_FAILED";
        }
        if (m.contains("packet loss") || m.contains("drop")) {
            return "PACKET_LOSS_OBSERVED";
        }
        if (m.contains("latency") || m.contains("rtt") || m.contains("timeout")) {
            return "LATENCY_OBSERVED";
        }
        if (m.contains("flap")) {
            return "INTERFACE_FLAPPING";
        }
        if (m.contains("config") && (m.contains("change") || m.contains("commit"))) {
            return "CONFIG_CHANGED";
        }
        if (m.contains("unreachable") || m.contains("no route")) {
            return "UNREACHABLE";
        }
        if (m.contains("congestion") || m.contains("queue full") || m.contains("utilization")) {
            return "CONGESTION_OBSERVED";
        }
        return "UNKNOWN";
    }

    private EventCategory categoryFor(String eventType, String message) {
        String e = eventType == null ? "" : eventType;
        if (e.startsWith("LINK") || e.contains("INTERFACE")) {
            return EventCategory.INTERFACE;
        }
        if (e.startsWith("OSPF") || e.startsWith("BGP") || e.startsWith("UNREACHABLE")) {
            return EventCategory.ROUTING;
        }
        if (e.startsWith("DNS")) {
            return EventCategory.DNS;
        }
        if (e.startsWith("CONGESTION") || e.startsWith("LATENCY")) {
            return EventCategory.PROBE;
        }
        if (e.startsWith("CONFIG")) {
            return EventCategory.CONFIG;
        }
        String m = message.toLowerCase(Locale.ROOT);
        if (m.contains("http")) {
            return EventCategory.HTTP;
        }
        return EventCategory.SYSTEM;
    }

    private String protocolFor(EventCategory category, String message) {
        return switch (category) {
            case INTERFACE -> "ETHERNET";
            case ROUTING -> message.toLowerCase(Locale.ROOT).contains("bgp") ? "BGP" : "OSPF";
            case DNS -> "DNS";
            case HTTP -> "HTTP";
            case PROBE -> "ICMP";
            case CONFIG -> "CONFIG";
            case SECURITY -> "SECURITY";
            default -> "SYSLOG";
        };
    }

    public static String template(String message) {
        String value = IPV4.matcher(message).replaceAll("<IP>");
        value = NUMBER.matcher(value).replaceAll("<NUM>");
        return truncate(value.replaceAll("\\s+", " ").trim(), 500);
    }

    public static Redacted redact(String value) {
        if (value == null) {
            return new Redacted(null, false);
        }
        Matcher matcher = SECRET.matcher(value);
        if (matcher.find()) {
            return new Redacted(matcher.replaceAll("$1=<REDACTED>"), true);
        }
        return new Redacted(value, false);
    }

    private Instant parseTimestamp(String value, Instant fallback) {
        if (value == null || "-".equals(value)) {
            return fallback;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ex) {
            try {
                return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException ignored) {
                return fallback;
            }
        }
    }

    private Instant parseBsdTime(String value, Instant fallback) {
        try {
            String normalized = value.replaceAll("\\s+", " ");
            String[] parts = normalized.split(" ");
            Month month = Month.valueOf(parts[0].toUpperCase(Locale.ROOT));
            int day = Integer.parseInt(parts[1]);
            String[] time = parts[2].split(":");
            int year = LocalDateTime.ofInstant(fallback, ZoneOffset.UTC).getYear();
            return LocalDateTime.of(year, month, day, Integer.parseInt(time[0]), Integer.parseInt(time[1]),
                    Integer.parseInt(time[2])).toInstant(ZoneOffset.UTC);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private int safePriority(String value) {
        try {
            return Math.max(0, Math.min(191, Integer.parseInt(value)));
        } catch (NumberFormatException ex) {
            return 13;
        }
    }

    private Severity severityFor(int priority) {
        return switch (priority % 8) {
            case 0 -> Severity.CRITICAL;
            case 1, 2 -> Severity.ERROR;
            case 3 -> Severity.ERROR;
            case 4 -> Severity.WARNING;
            case 5 -> Severity.NOTICE;
            case 6 -> Severity.INFO;
            default -> Severity.DEBUG;
        };
    }

    private String facilityFor(int priority) {
        String[] facilities = { "kern", "user", "mail", "daemon", "auth", "syslog", "lpr", "news", "uucp", "cron",
                "authpriv", "ftp", "ntp", "audit", "alert", "clock", "local0", "local1", "local2", "local3", "local4",
                "local5", "local6", "local7" };
        int index = priority / 8;
        return index < facilities.length ? facilities[index] : "unknown";
    }

    private static String truncate(String value, int max) {
        return value == null ? null : value.length() <= max ? value : value.substring(0, max);
    }

    public String attributesJson(Map<String, Object> attributes) {
        try {
            return objectMapper.writeValueAsString(attributes);
        } catch (RuntimeException ex) {
            return "{}";
        }
    }

    private record Parsed(String host, Instant timestamp, Severity severity, String facility, String message) {
    }

    public record Redacted(String value, boolean changed) {
    }
}
