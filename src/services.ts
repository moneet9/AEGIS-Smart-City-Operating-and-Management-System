import type { Alert, Approval, Asset, WorkOrder } from "./data";
import { assets, initialAlerts, initialApprovals, initialWorkOrders } from "./data";

export interface CityDataService {
  getAssets(): Promise<Asset[]>;
  getAlerts(): Promise<Alert[]>;
  getWorkOrders(): Promise<WorkOrder[]>;
  getApprovals(): Promise<Approval[]>;
  sendCommand(assetId: string, command: string): Promise<{ requestId: string }>;
}

const delay = <T,>(value: T, ms = 220) => new Promise<T>((resolve) => setTimeout(() => resolve(value), ms));

// Swap this implementation for REST/WebSocket adapters without changing UI contracts.
export class MockCityDataService implements CityDataService {
  getAssets = () => delay([...assets]);
  getAlerts = () => delay([...initialAlerts]);
  getWorkOrders = () => delay([...initialWorkOrders]);
  getApprovals = () => delay([...initialApprovals]);
  sendCommand = (_assetId: string, _command: string) =>
    delay({ requestId: `CMD-${Date.now().toString().slice(-6)}` }, 500);
}

export const cityService: CityDataService = new MockCityDataService();

export function downloadCsv(filename: string, rows: Record<string, string | number>[]) {
  if (!rows.length) return;
  const headers = Object.keys(rows[0]);
  const quote = (value: string | number) => `"${String(value).replaceAll('"', '""')}"`;
  const csv = [headers.join(","), ...rows.map((row) => headers.map((h) => quote(row[h])).join(","))].join("\n");
  const link = document.createElement("a");
  link.href = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
  link.download = filename;
  link.click();
  URL.revokeObjectURL(link.href);
}
