// Shared GET helper with abort timeout and bounded retry/backoff for transient
// upstream 429/502/503/504 responses (mirrors backend/security.py safe_get).

const RETRYABLE_STATUSES = new Set([429, 502, 503, 504]);
const MAX_RETRY_DELAY_SECONDS = 5;

export type FetchTextResult = {
  status: number;
  ok: boolean;
  text: string;
};

export type FetchTextOptions = {
  headers?: Record<string, string>;
  timeoutMs?: number;
  retries?: number;
};

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function retryDelaySeconds(response: Response, attempt: number): number {
  const retryAfter = response.headers?.get?.("retry-after") || "";
  if (/^\d+$/.test(retryAfter)) {
    return Math.min(Number(retryAfter), MAX_RETRY_DELAY_SECONDS);
  }
  return Math.min(Math.pow(2, attempt), MAX_RETRY_DELAY_SECONDS);
}

export async function fetchTextWithRetry(
  url: string,
  options: FetchTextOptions = {}
): Promise<FetchTextResult> {
  const { headers, timeoutMs = 30000, retries = 2 } = options;
  for (let attempt = 0; attempt <= retries; attempt += 1) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    let response: Response;
    let text: string;
    try {
      response = await fetch(url, {
        method: "GET",
        headers: headers || { Accept: "*/*" },
        signal: controller.signal,
      });
      text = await response.text();
    } finally {
      clearTimeout(timer);
    }
    if (RETRYABLE_STATUSES.has(response.status) && attempt < retries) {
      await sleep(retryDelaySeconds(response, attempt) * 1000);
      continue;
    }
    return { status: response.status, ok: response.ok, text };
  }
  throw new Error("Request failed after retries");
}
