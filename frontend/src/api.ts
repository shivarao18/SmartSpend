import type { ChatResponse, ImportReport, Overview, TransactionPage } from "./types";

async function readError(response: Response): Promise<string> {
  try {
    const body = (await response.json()) as { error?: string };
    return body.error || response.statusText;
  } catch {
    return response.statusText;
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, init);
  if (!response.ok) {
    throw new Error(await readError(response));
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export function getOverview() {
  return request<Overview>("/api/overview");
}

export function getTransactions(params: { category?: string; q?: string; page?: number }) {
  const query = new URLSearchParams();
  if (params.category) query.set("category", params.category);
  if (params.q) query.set("q", params.q);
  query.set("page", String(params.page ?? 0));
  query.set("size", "25");
  return request<TransactionPage>(`/api/transactions?${query.toString()}`);
}

export function ask(message: string, conversationId?: string) {
  return request<ChatResponse>("/api/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ message, conversationId }),
  });
}

export function loadSynthetic() {
  return request<ImportReport>("/api/imports/synthetic", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ replace: true, months: 12 }),
  });
}

export function uploadCsv(file: File) {
  const body = new FormData();
  body.append("file", file);
  return request<ImportReport>("/api/imports/csv?replace=true", { method: "POST", body });
}

export function resetLedger() {
  return request<void>("/api/imports", { method: "DELETE" });
}
