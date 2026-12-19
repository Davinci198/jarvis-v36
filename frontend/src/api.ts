// Small typed fetch wrapper for the JARVIS backend.

export type ApiError = Error & { status?: number };

function normalizeBase(baseUrl: string): string {
  return (baseUrl || "").trim().replace(/\/+$/, "");
}

export async function apiRequest<T>(
  baseUrl: string,
  path: string,
  options: { method?: string; body?: unknown; timeoutMs?: number } = {}
): Promise<T> {
  const base = normalizeBase(baseUrl);
  if (!base) {
    throw new Error("Setează întâi URL-ul serverului (tab SRC → SERVER URL).");
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), options.timeoutMs ?? 60000);
  try {
    const headers: Record<string, string> = { Accept: "application/json" };
    if (options.body !== undefined) headers["Content-Type"] = "application/json";
    const apiKey = process.env.EXPO_PUBLIC_API_KEY;
    if (apiKey) headers["X-API-Key"] = apiKey;

    const response = await fetch(`${base}${path}`, {
      method: options.method ?? "GET",
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal,
    });
    const text = await response.text();
    let data: any = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = null;
    }
    if (!response.ok) {
      const detail =
        data && typeof data.detail === "string" ? data.detail : `HTTP ${response.status}`;
      const error = new Error(detail) as ApiError;
      error.status = response.status;
      throw error;
    }
    return data as T;
  } catch (error: any) {
    if (error?.name === "AbortError") {
      throw new Error("Serverul nu a răspuns la timp — verifică URL-ul din SRC → SERVER URL.");
    }
    if (error instanceof TypeError && /network request failed/i.test(error.message || "")) {
      throw new Error("Nu mă pot conecta la server — verifică URL-ul din SRC → SERVER URL.");
    }
    throw error;
  } finally {
    clearTimeout(timer);
  }
}
