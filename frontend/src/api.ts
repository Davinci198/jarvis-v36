// Small typed fetch wrapper for the JARVIS backend.

import { log, safeUrl } from "@/src/utils/log";

export type ApiError = Error & { status?: number };

function normalizeBase(baseUrl: string): string {
  return (baseUrl || "").trim().replace(/\/+$/, "");
}

export async function apiRequest<T>(
  baseUrl: string,
  path: string,
  options: { method?: string; body?: unknown; timeoutMs?: number } = {}
): Promise<T> {
  const method = options.method ?? "GET";
  const base = normalizeBase(baseUrl);
  const target = base ? safeUrl(`${base}${path}`) : `(no backend)${path}`;
  const startedAt = Date.now();
  if (!base) {
    log.error("API_NO_BACKEND", `${method} ${path} — SERVER URL is empty (SRC → SERVER URL)`);
    throw new Error("Setează întâi URL-ul serverului (tab SRC → SERVER URL).");
  }
  log.info("API_REQ", `${method} ${target}`, `timeoutMs=${options.timeoutMs ?? 60000}`);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), options.timeoutMs ?? 60000);
  try {
    const headers: Record<string, string> = { Accept: "application/json" };
    if (options.body !== undefined) headers["Content-Type"] = "application/json";
    const apiKey = process.env.EXPO_PUBLIC_API_KEY;
    if (apiKey) headers["X-API-Key"] = apiKey;

    const response = await fetch(`${base}${path}`, {
      method,
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal,
    });
    const text = await response.text();
    log.info(
      "API_RES",
      `${method} ${path}`,
      `status=${response.status}`,
      `bytes=${text.length}`,
      `ms=${Date.now() - startedAt}`
    );
    let data: any = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = null;
      if (response.ok) {
        log.warn("API_BAD_JSON", `${method} ${path}`, `body=${text.slice(0, 240)}`);
      }
    }
    if (!response.ok) {
      const detail =
        data && typeof data.detail === "string" ? data.detail : `HTTP ${response.status}`;
      log.error(
        "API_HTTP_ERR",
        `${method} ${path}`,
        `status=${response.status}`,
        `detail=${detail}`,
        `body=${text.slice(0, 240)}`
      );
      const error = new Error(detail) as ApiError;
      error.status = response.status;
      throw error;
    }
    return data as T;
  } catch (error: any) {
    if (error?.name === "AbortError") {
      log.error("API_TIMEOUT", `${method} ${target}`, `afterMs=${Date.now() - startedAt}`);
      throw new Error("Serverul nu a răspuns la timp — verifică URL-ul din SRC → SERVER URL.");
    }
    if (error instanceof TypeError && /network request failed/i.test(error.message || "")) {
      log.error("API_NET_ERR", `${method} ${target}`, error);
      throw new Error("Nu mă pot conecta la server — verifică URL-ul din SRC → SERVER URL.");
    }
    if ((error as ApiError)?.status === undefined) {
      log.error("API_ERR", `${method} ${target}`, `afterMs=${Date.now() - startedAt}`, error);
    }
    throw error;
  } finally {
    clearTimeout(timer);
  }
}
