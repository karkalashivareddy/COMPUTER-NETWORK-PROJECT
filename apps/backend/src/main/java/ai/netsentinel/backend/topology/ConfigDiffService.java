package ai.netsentinel.backend.topology;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import ai.netsentinel.backend.common.Exceptions.NotFoundException;
import ai.netsentinel.backend.telemetry.SyslogParser;

@Service
public class ConfigDiffService {

    private final TopologyRepository topology;

    public ConfigDiffService(TopologyRepository topology) {
        this.topology = topology;
    }

    public TopologyDtos.ConfigDiff diff(String leftId, String rightId) {
        var left = topology.configuration(leftId)
                .orElseThrow(() -> new NotFoundException("Configuration snapshot not found: " + leftId));
        var right = topology.configuration(rightId)
                .orElseThrow(() -> new NotFoundException("Configuration snapshot not found: " + rightId));
        List<String> a = lines(SyslogParser.redact(left.content()).value());
        List<String> b = lines(SyslogParser.redact(right.content()).value());
        if (a.size() > 500 || b.size() > 500) {
            throw new IllegalArgumentException("Configuration diff is bounded to 500 lines per snapshot.");
        }
        List<TopologyDtos.DiffLine> diff = lcsDiff(a, b);
        return new TopologyDtos.ConfigDiff(leftId, rightId, diff,
                "Textual line diff of redacted snapshots. Change correlation is not proof of causality. Artifacts may be SIMULATED.");
    }

    private List<String> lines(String content) {
        return content == null ? List.of() : content.lines().toList();
    }

    private List<TopologyDtos.DiffLine> lcsDiff(List<String> a, List<String> b) {
        int[][] dp = new int[a.size() + 1][b.size() + 1];
        for (int i = a.size() - 1; i >= 0; i--) {
            for (int j = b.size() - 1; j >= 0; j--) {
                dp[i][j] = a.get(i).equals(b.get(j)) ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }
        List<TopologyDtos.DiffLine> result = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < a.size() && j < b.size()) {
            if (a.get(i).equals(b.get(j))) {
                result.add(new TopologyDtos.DiffLine("UNCHANGED", a.get(i)));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                result.add(new TopologyDtos.DiffLine("REMOVED", a.get(i++)));
            } else {
                result.add(new TopologyDtos.DiffLine("ADDED", b.get(j++)));
            }
        }
        while (i < a.size()) {
            result.add(new TopologyDtos.DiffLine("REMOVED", a.get(i++)));
        }
        while (j < b.size()) {
            result.add(new TopologyDtos.DiffLine("ADDED", b.get(j++)));
        }
        return result;
    }
}
