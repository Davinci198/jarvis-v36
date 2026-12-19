// Xtream Codes loader that runs directly on-device (no backend server).
// Mirrors backend/server.py /api/xtream/load: login, categories, streams -> channels.

import { fetchTextWithRetry } from "./http";

export type XtreamChannel = {
  id: string;
  name: string;
  url: string;
  logo: string | null;
  group: string | null;
  tvg_id: string | null;
  kind: "live" | "vod" | "series";
  stream_id?: number | string;
  series_id?: number | string;
};

const REQUEST_TIMEOUT_MS = 30000;

function normalizeHost(raw: string): string {
  let value = (raw || "").trim().replace(/\/+$/, "");
  if (!value) throw new Error("Completează hostul Xtream");
  if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(value)) value = `http://${value}`;
  let parsed: URL;
  try {
    parsed = new URL(value);
  } catch {
    throw new Error("Host Xtream invalid");
  }
  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    throw new Error("Host Xtream invalid");
  }
  return value;
}

function quote(value: string): string {
  return encodeURIComponent(value);
}

async function xtreamGet(
  host: string,
  params: Record<string, string>,
  timeoutMs = REQUEST_TIMEOUT_MS
): Promise<any> {
  const query = Object.keys(params)
    .map((key) => `${quote(key)}=${quote(String(params[key]))}`)
    .join("&");
  const url = `${host}/player_api.php?${query}`;
  let result: { status: number; ok: boolean; text: string };
  try {
    result = await fetchTextWithRetry(url, {
      headers: { Accept: "*/*" },
      timeoutMs,
    });
  } catch (error: any) {
    if (error?.name === "AbortError") throw new Error("Xtream server timeout");
    throw new Error(`Xtream server unreachable: ${error?.message || "network error"}`);
  }
  if (!result.ok) {
    throw new Error(`Xtream server HTTP ${result.status}`);
  }
  try {
    return JSON.parse(result.text);
  } catch {
    throw new Error("Xtream server returned invalid JSON");
  }
}

async function authenticate(host: string, username: string, password: string): Promise<void> {
  const info = await xtreamGet(host, { username, password });
  const userInfo = info && typeof info === "object" ? info.user_info : null;
  if (!userInfo || typeof userInfo !== "object" || !userInfo.auth) {
    throw new Error("Date Xtream invalide (user/par greșite)");
  }
}

function categoryMap(cats: any): Record<string, string> {
  const result: Record<string, string> = {};
  if (!Array.isArray(cats)) return result;
  for (const cat of cats) {
    if (cat && typeof cat === "object") {
      result[String(cat.category_id)] = String(cat.category_name || "");
    }
  }
  return result;
}

export async function loadXtreamDirect(
  rawHost: string,
  username: string,
  password: string,
  onProgress?: (event: string, detail?: string) => void
): Promise<{ sourceId: string; channels: XtreamChannel[] }> {
  const host = normalizeHost(rawHost);
  onProgress?.("XTREAM_STEP", "login");
  await authenticate(host, username, password);

  const call = (action: string) => xtreamGet(host, { username, password, action });
  onProgress?.("XTREAM_STEP", "fetch lists");
  const [liveCats, vodCats, seriesCats, liveStreams, vodStreams, seriesStreams] = await Promise.all([
    call("get_live_categories"),
    call("get_vod_categories"),
    call("get_series_categories"),
    call("get_live_streams"),
    call("get_vod_streams"),
    call("get_series"),
  ]);

  const liveMap = categoryMap(liveCats);
  const vodMap = categoryMap(vodCats);
  const seriesMap = categoryMap(seriesCats);
  const userQ = quote(username);
  const passQ = quote(password);
  const channels: XtreamChannel[] = [];

  if (Array.isArray(liveStreams)) {
    for (const stream of liveStreams) {
      if (!stream || typeof stream !== "object") continue;
      const sid = stream.stream_id;
      channels.push({
        id: `live-${sid}`,
        name: stream.name || "Unknown",
        logo: stream.stream_icon || null,
        group: liveMap[String(stream.category_id)] || null,
        tvg_id: stream.epg_channel_id || null,
        url: `${host}/live/${userQ}/${passQ}/${sid}.m3u8`,
        kind: "live",
        stream_id: sid,
      });
    }
  }
  if (Array.isArray(vodStreams)) {
    for (const stream of vodStreams) {
      if (!stream || typeof stream !== "object") continue;
      const sid = stream.stream_id;
      const ext = quote(String(stream.container_extension || "mp4"));
      channels.push({
        id: `vod-${sid}`,
        name: stream.name || "Unknown",
        logo: stream.stream_icon || null,
        group: vodMap[String(stream.category_id)] || null,
        tvg_id: null,
        url: `${host}/movie/${userQ}/${passQ}/${sid}.${ext}`,
        kind: "vod",
        stream_id: sid,
      });
    }
  }
  if (Array.isArray(seriesStreams)) {
    for (const stream of seriesStreams) {
      if (!stream || typeof stream !== "object") continue;
      const sid = stream.series_id;
      channels.push({
        id: `series-${sid}`,
        name: stream.name || "Unknown",
        logo: stream.cover || null,
        group: seriesMap[String(stream.category_id)] || null,
        tvg_id: null,
        url: "",
        kind: "series",
        series_id: sid,
      });
    }
  }

  // Not persisted: channels embed account credentials (store redacts them on disk).
  const sourceId = `local-xtream-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
  onProgress?.("XTREAM_DONE", `channels=${channels.length}`);
  return { sourceId, channels };
}
