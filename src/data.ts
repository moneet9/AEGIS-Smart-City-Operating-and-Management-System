export type Role = "Viewer" | "Operator" | "Supervisor" | "Admin";
export type Severity = "critical" | "warning" | "normal" | "offline";
export type AssetStatus = "Operational" | "Warning" | "Critical" | "Offline";

export interface Department {
  id: string;
  name: string;
  short: string;
  icon: string;
  assetLabel: string;
  total: number;
  kpis: { label: string; value: string; delta: number; unit?: string }[];
}

export interface Asset {
  id: string;
  name: string;
  department: string;
  ward: string;
  type: string;
  status: AssetStatus;
  reading: string;
  updatedAt: string;
  health: number;
}

export interface Alert {
  id: string;
  title: string;
  department: string;
  ward: string;
  severity: Severity;
  status: "Open" | "Acknowledged" | "Resolved";
  time: string;
  asset: string;
  owner?: string;
}

export interface WorkOrder {
  id: string;
  title: string;
  asset: string;
  ward: string;
  priority: "Critical" | "High" | "Medium" | "Low";
  status: "Open" | "In progress" | "Blocked" | "Complete";
  assignee: string;
  due: string;
}

export interface Approval {
  id: string;
  command: string;
  asset: string;
  requestedBy: string;
  requestedAt: string;
  reason?: string;
  risk: "High" | "Medium" | "Low";
  status: "Pending" | "Approved" | "Rejected";
}

export const wards = [
  "All wards",
  "Central",
  "North",
  "South",
  "East",
  "West",
  "Riverside",
  "Industrial",
  "Old City",
];

export const departments: Department[] = [
  { id: "air", name: "Air Quality", short: "AQ", icon: "wind", assetLabel: "AQ sensors", total: 184, kpis: [{ label: "City AQI", value: "72", delta: -8 }, { label: "PM2.5", value: "31", unit: "µg/m³", delta: -4 }, { label: "Hotspots", value: "6", delta: 2 }] },
  { id: "water-quality", name: "Water Quality", short: "WQ", icon: "droplet", assetLabel: "Quality sensors", total: 286, kpis: [{ label: "Quality index", value: "94", delta: 2 }, { label: "Residual chlorine", value: "0.7", unit: "mg/L", delta: 1 }, { label: "Exceptions", value: "3", delta: -2 }] },
  { id: "noise", name: "Noise", short: "NS", icon: "volume", assetLabel: "Noise meters", total: 138, kpis: [{ label: "Avg. noise", value: "61", unit: "dB", delta: 3 }, { label: "Quiet zones", value: "92%", delta: 1 }, { label: "Breaches", value: "12", delta: 4 }] },
  { id: "light-pollution", name: "Light Pollution", short: "LP", icon: "sun", assetLabel: "Light sensors", total: 112, kpis: [{ label: "Sky glow", value: "18.4", unit: "mag", delta: -2 }, { label: "Dark zones", value: "86%", delta: 1 }, { label: "Spill events", value: "8", delta: -3 }] },
  { id: "pollution", name: "Pollution Index", short: "PI", icon: "activity", assetLabel: "Index nodes", total: 164, kpis: [{ label: "Composite index", value: "68", delta: -5 }, { label: "Compliant zones", value: "91%", delta: 2 }, { label: "Hotspots", value: "9", delta: 1 }] },
  { id: "electricity", name: "Electricity", short: "EL", icon: "bolt", assetLabel: "Grid assets", total: 50, kpis: [{ label: "Grid load", value: "68.4", unit: "MW", delta: 4 }, { label: "Availability", value: "99.6%", delta: 1 }, { label: "Outages", value: "2", delta: -1 }] },
  { id: "water-supply", name: "Water Supply", short: "WS", icon: "waves", assetLabel: "Network assets", total: 15, kpis: [{ label: "Supply", value: "242", unit: "MLD", delta: 2 }, { label: "Pressure", value: "3.8", unit: "bar", delta: -1 }, { label: "Leakage", value: "7.2%", delta: -3 }] },
  { id: "street-lighting", name: "Street Lighting", short: "SL", icon: "lamp", assetLabel: "Street lights", total: 12420, kpis: [{ label: "Online", value: "98.2%", delta: 1 }, { label: "Energy today", value: "31.8", unit: "MWh", delta: -4 }, { label: "Faults", value: "42", delta: -8 }] },
  { id: "gas-industry", name: "Gas & Industry", short: "GI", icon: "factory", assetLabel: "Industrial sensors", total: 204, kpis: [{ label: "Gas pressure", value: "4.2", unit: "bar", delta: 1 }, { label: "Compliant", value: "96%", delta: 2 }, { label: "Leak alerts", value: "1", delta: -2 }] },
  { id: "traffic", name: "Traffic", short: "TR", icon: "signal", assetLabel: "Traffic signals", total: 80, kpis: [{ label: "Avg. speed", value: "31", unit: "km/h", delta: 5 }, { label: "Congestion", value: "34%", delta: -6 }, { label: "Signals online", value: "78/80", delta: 0 }] },
  { id: "vehicles", name: "Vehicles & Parking", short: "VP", icon: "car", assetLabel: "Mobility assets", total: 642, kpis: [{ label: "Parking occupancy", value: "73%", delta: 4 }, { label: "Challans today", value: "1,284", delta: 8 }, { label: "EV bays free", value: "84", delta: -2 }] },
  { id: "infrastructure", name: "Infrastructure", short: "IN", icon: "building", assetLabel: "Buildings", total: 3000, kpis: [{ label: "Health score", value: "87", delta: 2 }, { label: "Inspections due", value: "46", delta: -4 }, { label: "Critical assets", value: "7", delta: 1 }] },
  { id: "waste", name: "Waste", short: "WM", icon: "trash", assetLabel: "Waste assets", total: 482, kpis: [{ label: "Collection", value: "92%", delta: 3 }, { label: "Bins full", value: "38", delta: -8 }, { label: "Fleet active", value: "64/70", delta: 1 }] },
  { id: "health", name: "Health & Emergency", short: "HE", icon: "heart", assetLabel: "Response units", total: 96, kpis: [{ label: "Avg. response", value: "7:42", unit: "min", delta: -7 }, { label: "Units available", value: "61", delta: 3 }, { label: "Open incidents", value: "14", delta: 2 }] },
  { id: "weather", name: "Weather & Flood", short: "WF", icon: "cloud", assetLabel: "Weather sensors", total: 174, kpis: [{ label: "Temperature", value: "28°", unit: "C", delta: 2 }, { label: "Rainfall", value: "12.4", unit: "mm", delta: 6 }, { label: "Flood risk", value: "Moderate", delta: 0 }] },
  { id: "municipal", name: "Municipal Services", short: "MS", icon: "receipt", assetLabel: "Service counters", total: 84, kpis: [{ label: "Requests closed", value: "91%", delta: 4 }, { label: "Tax collection", value: "₹8.4Cr", delta: 7 }, { label: "SLA breaches", value: "18", delta: -6 }] },
];

const types: Record<string, string[]> = {
  air: ["PM sensor", "AQ station"], "water-quality": ["pH probe", "Chlorine meter"],
  noise: ["Noise meter", "Acoustic node"], "light-pollution": ["Sky sensor", "Lux meter"],
  pollution: ["Composite node", "Emission sensor"], electricity: ["Transformer", "Feeder"],
  "water-supply": ["Pumping station", "Flow meter"], "street-lighting": ["LED luminaire", "Controller"],
  "gas-industry": ["Gas detector", "Stack monitor"], traffic: ["Signal", "Loop detector"],
  vehicles: ["Parking gateway", "ANPR camera"], infrastructure: ["Building", "Bridge sensor"],
  waste: ["Smart bin", "Collection vehicle"], health: ["Ambulance", "Emergency hub"],
  weather: ["Rain gauge", "Flood sensor"], municipal: ["Service kiosk", "Billing node"],
};

const statuses: AssetStatus[] = ["Operational", "Operational", "Operational", "Operational", "Warning", "Critical", "Offline"];

export const assets: Asset[] = departments.flatMap((department, di) =>
  Array.from({ length: 24 }, (_, i) => {
    const status = statuses[(i * 3 + di) % statuses.length];
    return {
      id: `${department.short}-${String(i + 1).padStart(4, "0")}`,
      name: `${types[department.id][i % 2]} ${String(i + 1).padStart(2, "0")}`,
      department: department.id,
      ward: wards[1 + ((i + di) % 8)],
      type: types[department.id][i % 2],
      status,
      reading: status === "Offline" ? "No data" : `${Math.round(42 + ((i * 13 + di * 7) % 56))}${i % 3 === 0 ? "%" : ""}`,
      updatedAt: status === "Offline" ? "24m ago" : `${1 + ((i + di) % 9)}m ago`,
      health: status === "Operational" ? 88 + (i % 12) : status === "Warning" ? 68 + (i % 12) : status === "Critical" ? 42 + (i % 15) : 0,
    };
  }),
);

export const initialAlerts: Alert[] = [
  { id: "ALT-2408", title: "Transformer temperature above threshold", department: "electricity", ward: "Industrial", severity: "critical", status: "Open", time: "2m ago", asset: "EL-0009" },
  { id: "ALT-2407", title: "Flood level rising rapidly", department: "weather", ward: "Riverside", severity: "critical", status: "Acknowledged", time: "6m ago", asset: "WF-0018", owner: "Maya Rao" },
  { id: "ALT-2406", title: "Residual chlorine below target", department: "water-quality", ward: "North", severity: "warning", status: "Open", time: "11m ago", asset: "WQ-0006" },
  { id: "ALT-2405", title: "Signal controller not responding", department: "traffic", ward: "Central", severity: "warning", status: "Open", time: "18m ago", asset: "TR-0014" },
  { id: "ALT-2404", title: "Emergency response SLA at risk", department: "health", ward: "Old City", severity: "warning", status: "Acknowledged", time: "24m ago", asset: "HE-0011", owner: "Arun Das" },
  { id: "ALT-2403", title: "Air quality sensor communication lost", department: "air", ward: "West", severity: "offline", status: "Open", time: "31m ago", asset: "AQ-0021" },
];

export const initialWorkOrders: WorkOrder[] = [
  { id: "WO-1048", title: "Inspect transformer cooling bank", asset: "EL-0009", ward: "Industrial", priority: "Critical", status: "In progress", assignee: "Grid Team 2", due: "Today, 16:30" },
  { id: "WO-1047", title: "Calibrate chlorine probe", asset: "WQ-0006", ward: "North", priority: "High", status: "Open", assignee: "Water Ops", due: "Today, 18:00" },
  { id: "WO-1046", title: "Replace signal controller PSU", asset: "TR-0014", ward: "Central", priority: "High", status: "Blocked", assignee: "Traffic Field 1", due: "Tomorrow" },
  { id: "WO-1045", title: "Clear storm drain debris", asset: "WF-0018", ward: "Riverside", priority: "Critical", status: "In progress", assignee: "Flood Unit", due: "Today, 15:00" },
  { id: "WO-1044", title: "Smart bin battery replacement", asset: "WM-0017", ward: "East", priority: "Medium", status: "Complete", assignee: "Waste Route 4", due: "Completed" },
];

export const initialApprovals: Approval[] = [
  { id: "APR-773", command: "Isolate feeder F-12", asset: "EL-0012", requestedBy: "Nina Shah", requestedAt: "4m ago", risk: "High", status: "Pending" },
  { id: "APR-772", command: "Override signal plan", asset: "TR-0004", requestedBy: "Kabir Mehta", requestedAt: "12m ago", risk: "Medium", status: "Pending" },
  { id: "APR-771", command: "Start backup pump", asset: "WS-0007", requestedBy: "Maya Rao", requestedAt: "23m ago", risk: "Medium", status: "Pending" },
];

export const trendData = [54, 58, 56, 61, 64, 62, 68, 71, 69, 75, 78, 74, 80, 83, 81, 86, 84, 88, 87, 91];
