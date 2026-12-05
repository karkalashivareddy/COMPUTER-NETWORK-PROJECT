import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

import { formatDateTime, formatTime } from "../lib/format";

const axisStyle = { fill: "#5f7592", fontSize: 10, fontFamily: "var(--font-mono)" };
const tooltipStyle = {
  background: "#0b1420",
  border: "1px solid rgba(125,165,214,0.24)",
  borderRadius: 10,
  fontSize: 12,
  color: "#e6eefb",
};

export function EventRateChart({ data }: { data: { bucket: string; count: number; errors?: number }[] }) {
  if (data.length === 0) {
    return <div className="empty">No event-rate buckets stored for this window.</div>;
  }
  return (
    <ResponsiveContainer width="100%" height={240}>
      <AreaChart data={data} margin={{ top: 8, right: 12, left: -10, bottom: 0 }}>
        <defs>
          <linearGradient id="rateFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#5eead4" stopOpacity={0.34} />
            <stop offset="100%" stopColor="#5eead4" stopOpacity={0.02} />
          </linearGradient>
        </defs>
        <CartesianGrid stroke="rgba(125,165,214,0.08)" vertical={false} />
        <XAxis
          dataKey="bucket"
          tick={axisStyle}
          tickFormatter={(value: string) => formatTime(value)}
          interval="preserveStartEnd"
          axisLine={false}
          tickLine={false}
        />
        <YAxis tick={axisStyle} axisLine={false} tickLine={false} width={40} allowDecimals={false} />
        <Tooltip
          contentStyle={tooltipStyle}
          labelFormatter={(value: unknown) => formatDateTime(String(value))}
          formatter={(value: unknown, name: unknown) => [value as number, name === "count" ? "events" : String(name)]}
        />
        <Area type="monotone" dataKey="count" stroke="#5eead4" strokeWidth={2} fill="url(#rateFill)" name="count" />
      </AreaChart>
    </ResponsiveContainer>
  );
}

export function SeverityBars({ data }: { data: { label: string; value: number; color: string }[] }) {
  return (
    <ResponsiveContainer width="100%" height={190}>
      <BarChart data={data} margin={{ top: 8, right: 8, left: -16, bottom: 0 }}>
        <CartesianGrid stroke="rgba(125,165,214,0.08)" vertical={false} />
        <XAxis dataKey="label" tick={axisStyle} axisLine={false} tickLine={false} />
        <YAxis tick={axisStyle} axisLine={false} tickLine={false} width={36} allowDecimals={false} />
        <Tooltip contentStyle={tooltipStyle} />
        <Bar dataKey="value" radius={[4, 4, 0, 0]}>
          {data.map((entry) => (
            <Cell key={entry.label} fill={entry.color} />
          ))}
        </Bar>
      </BarChart>
    </ResponsiveContainer>
  );
}

export function MetricSeriesChart({
  data,
  metric,
  unit,
}: {
  data: Record<string, unknown>[];
  metric: string;
  unit?: string;
}) {
  if (data.length === 0) {
    return <div className="empty">No stored samples for {metric}.</div>;
  }
  return (
    <ResponsiveContainer width="100%" height={250}>
      <LineChart data={data} margin={{ top: 8, right: 14, left: -8, bottom: 0 }}>
        <CartesianGrid stroke="rgba(125,165,214,0.08)" vertical={false} />
        <XAxis
          dataKey="bucket"
          tick={axisStyle}
          tickFormatter={(value: string) => formatTime(value)}
          interval="preserveStartEnd"
          axisLine={false}
          tickLine={false}
        />
        <YAxis tick={axisStyle} axisLine={false} tickLine={false} width={48} />
        <Tooltip
          contentStyle={tooltipStyle}
          labelFormatter={(value: unknown) => formatDateTime(String(value))}
          formatter={(value: unknown) => [`${value as number} ${unit ?? ""}`.trim(), metric]}
        />
        <Line type="monotone" dataKey="average" stroke="#60a5fa" strokeWidth={2} dot={false} name="average" />
        <Line
          type="monotone"
          dataKey="maximum"
          stroke="#fbbf24"
          strokeWidth={1.4}
          strokeDasharray="4 3"
          dot={false}
          name="maximum"
        />
      </LineChart>
    </ResponsiveContainer>
  );
}

export function ContributionBars({ data }: { data: { feature: string; value: number }[] }) {
  if (data.length === 0) {
    return <div className="empty">No feature contributions were returned by the diagnosis.</div>;
  }
  return (
    <ResponsiveContainer width="100%" height={Math.max(160, data.length * 30)}>
      <BarChart data={data} layout="vertical" margin={{ top: 4, right: 18, left: 10, bottom: 0 }}>
        <CartesianGrid stroke="rgba(125,165,214,0.08)" horizontal={false} />
        <XAxis type="number" tick={axisStyle} axisLine={false} tickLine={false} />
        <YAxis type="category" dataKey="feature" tick={axisStyle} width={130} axisLine={false} tickLine={false} />
        <Tooltip contentStyle={tooltipStyle} />
        <Bar dataKey="value" radius={[0, 4, 4, 0]}>
          {data.map((entry) => (
            <Cell key={entry.feature} fill={entry.value >= 0 ? "#5eead4" : "#fb7185"} />
          ))}
        </Bar>
      </BarChart>
    </ResponsiveContainer>
  );
}
