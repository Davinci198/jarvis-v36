// Logging helpers that surface app events in `adb logcat` (tag: ReactNativeJS).
// All lines start with "[JARVIS]" so they can be filtered with:
//   adb logcat -s ReactNativeJS | grep JARVIS

const PREFIX = "[JARVIS]";

function serialize(value: unknown): string {
  if (typeof value === "string") return value;
  if (value instanceof Error) {
    const stack = (value.stack || "").split("\n").slice(0, 5).join(" <- ");
    const cause = (value as Error & { cause?: unknown }).cause;
    const causeText = cause ? ` cause=${serialize(cause)}` : "";
    return `${value.name}: ${value.message}${causeText}${stack ? ` | ${stack}` : ""}`;
  }
  if (value === null || value === undefined) return String(value);
  if (typeof value === "object") {
    try {
      return JSON.stringify(value);
    } catch {
      return String(value);
    }
  }
  return String(value);
}

function emit(level: "log" | "warn" | "error", tag: string, args: unknown[]): void {
  // console.* is forwarded to native logcat as "ReactNativeJS" in dev and release.
  console[level](`${PREFIX} ${tag}`, ...args.map(serialize));
}

export const log = {
  info: (tag: string, ...args: unknown[]) => emit("log", tag, args),
  warn: (tag: string, ...args: unknown[]) => emit("warn", tag, args),
  error: (tag: string, ...args: unknown[]) => emit("error", tag, args),
};

const SENSITIVE_QUERY = /pass|token|secret|key|auth|mac/i;

export function safeUrl(raw: string): string {
  if (!raw) return "(empty)";
  try {
    const url = new URL(raw);
    const auth = url.username || url.password ? "***@" : "";
    const query = url.search
      ? `?${Array.from(url.searchParams.keys())
          .filter((key, index, all) => all.indexOf(key) === index)
          .map((key) =>
            SENSITIVE_QUERY.test(key) ? `${key}=***` : `${key}=${url.searchParams.getAll(key).join(",")}`
          )
          .join("&")}`
      : "";
    return `${url.protocol}//${auth}${url.host}${url.pathname}${query}`;
  } catch {
    return raw.length > 140 ? `${raw.slice(0, 140)}…` : raw;
  }
}
