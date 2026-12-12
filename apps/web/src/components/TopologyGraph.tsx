import { useMemo } from "react";
import { useNavigate } from "react-router-dom";

import type { DeviceNode, LinkEdge } from "../lib/types";

interface TopologyGraphProps {
  devices: DeviceNode[];
  links: LinkEdge[];
  height?: number;
}

const KIND_COLOR: Record<string, string> = {
  ROUTER: "var(--topo-router)",
  SWITCH: "var(--topo-switch)",
  HOST: "var(--topo-host)",
  FIREWALL: "var(--topo-firewall)",
};

function observedColor(device: DeviceNode): string {
  switch ((device.observedState ?? "").toUpperCase()) {
    case "UP":
      return "var(--topo-up)";
    case "DOWN":
      return "var(--topo-down)";
    case "DEGRADED":
      return "var(--topo-firewall)";
    default:
      return KIND_COLOR[device.kind] ?? "var(--topo-unknown)";
  }
}

export function TopologyGraph({ devices, links, height = 520 }: TopologyGraphProps) {
  const navigate = useNavigate();

  const layout = useMemo(() => {
    if (devices.length === 0) return { width: 1000, height: 580, positions: new Map<string, { x: number; y: number }>() };
    const xs = devices.map((device) => device.x || 0);
    const ys = devices.map((device) => device.y || 0);
    const minX = Math.min(...xs);
    const maxX = Math.max(...xs);
    const minY = Math.min(...ys);
    const maxY = Math.max(...ys);
    const width = 1000;
    const graphHeight = 580;
    const padX = 80;
    const padY = 60;
    const spanX = maxX - minX || 1;
    const spanY = maxY - minY || 1;
    const positions = new Map<string, { x: number; y: number }>();
    for (const device of devices) {
      positions.set(device.id, {
        x: padX + ((device.x - minX) / spanX) * (width - padX * 2),
        y: padY + ((device.y - minY) / spanY) * (graphHeight - padY * 2),
      });
    }
    return { width, height: graphHeight, positions };
  }, [devices]);

  const heightPx = height;

  return (
    <div className="topo-canvas" style={{ aspectRatio: `1000 / ${layout.height}`, minHeight: heightPx }}>
      <svg className="topo-svg" viewBox={`0 0 ${layout.width} ${layout.height}`} role="img" aria-label="Network topology graph">
        <defs>
          <filter id="topo-glow" x="-60%" y="-60%" width="220%" height="220%">
            <feGaussianBlur stdDeviation="3.4" result="blur" />
            <feMerge>
              <feMergeNode in="blur" />
              <feMergeNode in="SourceGraphic" />
            </feMerge>
          </filter>
        </defs>
        {links.map((link) => {
          const from = layout.positions.get(link.source);
          const to = layout.positions.get(link.target);
          if (!from || !to) return null;
          const down = (link.observedState ?? "").toUpperCase() === "DOWN";
          return (
            <g key={link.id}>
              <line
                x1={from.x}
                y1={from.y}
                x2={to.x}
                y2={to.y}
                stroke={down ? "var(--topo-down)" : "var(--topo-link)"}
                strokeWidth={down ? 2.2 : 1.5}
                strokeDasharray={down ? "5 4" : undefined}
              />
              <text
                x={(from.x + to.x) / 2}
                y={(from.y + to.y) / 2 - 5}
                fill="var(--topo-unknown)"
                fontSize={8}
                textAnchor="middle"
                fontFamily="var(--font-mono)"
              >
                {link.capacityMbps >= 1000 ? `${link.capacityMbps / 1000}G` : `${link.capacityMbps}M`}
              </text>
            </g>
          );
        })}
        {devices.map((device) => {
          const point = layout.positions.get(device.id);
          if (!point) return null;
          const color = observedColor(device);
          const radius = device.kind === "ROUTER" ? 15 : device.kind === "HOST" ? 10 : 12;
          return (
            <g
              key={device.id}
              className="topo-node"
              transform={`translate(${point.x},${point.y})`}
              onClick={() => navigate(`/devices/${device.id}`)}
              role="link"
              tabIndex={0}
              onKeyDown={(event) => {
                if (event.key === "Enter" || event.key === " ") navigate(`/devices/${device.id}`);
              }}
            >
              <circle r={radius + 6} fill={color} opacity={0.09} />
              <circle r={radius} fill="var(--topo-node-fill)" stroke={color} strokeWidth={2.2} />
              <circle r={3} fill={color} />
              {device.openIncidents > 0 && (
                <>
                  <circle cx={radius - 2} cy={-(radius - 2)} r={6} fill="var(--topo-down)" />
                  <text x={radius - 2} y={-(radius - 5)} fontSize={7.5} fill="#ffffff" fontWeight={700}>
                    {device.openIncidents}
                  </text>
                </>
              )}
              <text y={radius + 14}>{device.name}</text>
              <text y={radius + 24} className="sub">
                {device.managementIp}
              </text>
            </g>
          );
        })}
      </svg>
      <div className="topo-legend">
        <span className="legend-item">
          <span className="legend-swatch" style={{ background: "var(--topo-up)" }} /> Observed UP
        </span>
        <span className="legend-item">
          <span className="legend-swatch" style={{ background: "var(--topo-down)" }} /> Observed DOWN
        </span>
        <span className="legend-item">
          <span className="legend-swatch" style={{ background: "var(--topo-router)" }} /> Router (no observation)
        </span>
        <span className="legend-item">
          <span className="legend-swatch" style={{ background: "var(--topo-host)" }} /> Host (no observation)
        </span>
        <span className="legend-item">Click a node for device detail</span>
      </div>
    </div>
  );
}
