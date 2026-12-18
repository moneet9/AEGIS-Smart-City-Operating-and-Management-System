import type { Alert, Approval, Asset, WorkOrder } from "./data";

export interface CityDataService {
  getAssets(): Promise<Asset[]>;
  getAlerts(): Promise<Alert[]>;
  getWorkOrders(): Promise<WorkOrder[]>;
  getApprovals(): Promise<Approval[]>;
  sendCommand(assetId: string, command: string): Promise<{ requestId: string }>;
  askAssistant(question: string, assetId?: string): Promise<AssistantAnswer>;
}

export interface AssistantAnswer {
  assetId: string | null;
  answer: string;
  forecast: unknown | null;
  sources: { citation: number; title: string; source: string; category: string; chunk: number; chunks: number }[];
}

const API_URL = import.meta.env.VITE_API_URL ?? "http://localhost:8080/api";

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_URL}${path}`, {
    ...init,
    headers: { "Content-Type": "application/json", ...init?.headers },
  });
  if (!response.ok) throw new Error(`AEGIS API request failed (${response.status} ${response.statusText})`);
  return response.json() as Promise<T>;
}

export class ApiCityDataService implements CityDataService {
  getAssets = () => request<Asset[]>("/assets");
  getAlerts = () => request<Alert[]>("/alerts");
  getWorkOrders = () => request<WorkOrder[]>("/work-orders");
  getApprovals = () => request<Approval[]>("/approvals");
  sendCommand = (assetId: string, command: string) =>
    request<{ requestId: string }>(`/assets/${encodeURIComponent(assetId)}/commands`, {
      method: "POST",
      body: JSON.stringify({ command, reason: "Requested from AEGIS dashboard" }),
    });
  askAssistant = (question: string, assetId?: string) =>
    request<AssistantAnswer>("/ai/insights", {
      method: "POST",
      body: JSON.stringify({ question, assetId }),
    });
}

export const cityService: CityDataService = new ApiCityDataService();

export function downloadCsv(filename: string, rows: Record<string, string | number>[]) {
  if (!rows.length) return;
  const headers = Object.keys(rows[0]);
  const quote = (value: string | number) => `"${String(value).replace(/"/g, '""')}"`;
  const csv = [headers.join(","), ...rows.map((row) => headers.map((h) => quote(row[h])).join(","))].join("\n");
  const link = document.createElement("a");
  link.href = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
  link.download = filename;
  link.click();
  URL.revokeObjectURL(link.href);
}
