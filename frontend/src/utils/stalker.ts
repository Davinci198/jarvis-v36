// MAG/Stalker Portal client that runs directly on-device (no backend server).
// Mirrors backend/stalker.py: handshake -> get_profile -> live/VOD/series lists
// -> create_link resolved lazily when a channel is opened.

import { fetchTextWithRetry } from "./http";

export const STALKER_UA =
  "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 " +
  "(KHTML, like Gecko) Mag200 stbapp ver: 2 rev: 250 Safari/533.3";

const MAC_RE = /^[0-9A-Fa-f]{2}([:\-][0-9A-Fa-f]{2}){5}$/;
const URL_MAC_RE = /(?:^|[?&])mac=([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})/i;
const LINK_PREFIX_RE = /^(?:ffmpeg|ffrt\d*|ffmpegv\d*|auto)\s+/i;
const STALKER_TIMEOUT_MS = 30000;
const TOKEN_TTL_MS = 600000;
const MAX_PAGES = 50;
const STB_VER =
  "ImageDescription: 0.2.18-r23-250; ImageDate: Fri Aug 31 10:56:56 EEST 2018; " +
  "Portal version: 5.6.1; API Version: JS API version: 343; " +
  "STB API version: 146; Player Engine version: 0x58c";

export class StalkerError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "StalkerError";
  }
}

export type StalkerPortal = {
  root: string;
  apiUrl: string;
  referer: string;
  host: string;
};

export type StalkerChannel = {
  id: string;
  name: string;
  url: string;
  logo: string | null;
  group: string | null;
  tvg_id: string | null;
  kind: "live" | "vod" | "series";
  stalker: true;
  cmd?: string;
};

export type StalkerLoadResult = {
  sourceId: string;
  portal: string;
  mac: string;
  count: number;
  channels: StalkerChannel[];
  account: Record<string, unknown>;
  warnings: string[];
};

type ProgressFn = (event: string, detail?: string) => void;
type JsonDict = Record<string, any>;

export function normalizeMac(mac: string): string {
  if (typeof mac !== "string" || !MAC_RE.test(mac.trim())) {
    throw new StalkerError("MAC invalid (format AA:BB:CC:DD:EE:FF)");
  }
  return mac.trim().replace(/-/g, ":").toUpperCase();
}

export function detectMacFromUrl(url: string): string | null {
  let decoded = url || "";
  try {
    decoded = decodeURIComponent(decoded);
  } catch {
    // Keep the raw URL when it contains malformed percent escapes.
  }
  const match = URL_MAC_RE.exec(decoded);
  return match ? match[1].replace(/-/g, ":").toUpperCase() : null;
}

export function normalizePortal(raw: string): StalkerPortal {
  if (typeof raw !== "string" || !raw.trim()) {
    throw new StalkerError("Portal URL is empty");
  }
  let value = raw.trim();
  if (value.length > 2048) throw new StalkerError("Portal URL is too long");
  if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(value)) value = `http://${value}`;
  value = value.replace(/\/+$/, "");
  let parsed: URL;
  try {
    parsed = new URL(value);
  } catch {
    throw new StalkerError("Invalid portal URL");
  }
  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    throw new StalkerError("Invalid portal URL");
  }
  let path = parsed.pathname.replace(/\/+$/, "");
  const lower = path.toLowerCase();
  if (lower.endsWith("/portal.php")) path = path.slice(0, -"/portal.php".length);
  if (lower.endsWith("/server/load.php")) path = path.slice(0, -"/server/load.php".length);
  if (path.endsWith("/c")) path = path.slice(0, -2);
  const root = `${parsed.protocol}//${parsed.host}${path}`.replace(/\/+$/, "");
  return {
    root,
    apiUrl: `${root}/server/load.php`,
    referer: `${root}/c/`,
    host: parsed.hostname || "",
  };
}

export function stalkerHeaders(
  portal: StalkerPortal,
  mac: string,
  token?: string | null
): Record<string, string> {
  const headers: Record<string, string> = {
    "User-Agent": STALKER_UA,
    Referer: portal.referer,
    Accept: "*/*",
    "X-User-Agent": "Model: MAG250; Link: WiFi",
    Cookie: `mac=${mac}; stb_lang=en; timezone=Europe/Bucharest`,
  };
  if (token) headers.Authorization = `Bearer ${token}`;
  return headers;
}

// --- tiny hash implementations (MD5 + SHA-256) for MAG device ids -------------
// Device ids only hash ASCII strings (MAC / serial), so we avoid native deps.

function asciiBytes(input: string): Uint8Array {
  const out = new Uint8Array(input.length);
  for (let i = 0; i < input.length; i += 1) out[i] = input.charCodeAt(i) & 0xff;
  return out;
}

function toHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i += 1) out += bytes[i].toString(16).padStart(2, "0");
  return out;
}

function wordToHex(w: number): string {
  return (w >>> 0).toString(16).padStart(8, "0");
}

function md5Hex(input: string): string {
  const bytes = asciiBytes(input);
  const bitLen = bytes.length * 8;
  const paddedLen = (((bytes.length + 8) >> 6) + 1) << 6;
  const padded = new Uint8Array(paddedLen);
  padded.set(bytes);
  padded[bytes.length] = 0x80;
  const view = new DataView(padded.buffer);
  view.setUint32(paddedLen - 8, bitLen >>> 0, true);
  view.setUint32(paddedLen - 4, Math.floor(bitLen / 0x100000000), true);
  const S = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
  const K = new Uint32Array(64);
  for (let i = 0; i < 64; i += 1) K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 4294967296) >>> 0;
  let a0 = 0x67452301;
  let b0 = 0xefcdab89;
  let c0 = 0x98badcfe;
  let d0 = 0x10325476;
  const M = new Uint32Array(16);
  for (let off = 0; off < paddedLen; off += 64) {
    for (let i = 0; i < 16; i += 1) M[i] = view.getUint32(off + i * 4, true);
    let A = a0;
    let B = b0;
    let C = c0;
    let D = d0;
    for (let i = 0; i < 64; i += 1) {
      let F: number;
      let g: number;
      if (i < 16) {
        F = (B & C) | (~B & D);
        g = i;
      } else if (i < 32) {
        F = (D & B) | (~D & C);
        g = (5 * i + 1) % 16;
      } else if (i < 48) {
        F = B ^ C ^ D;
        g = (3 * i + 5) % 16;
      } else {
        F = C ^ (B | ~D);
        g = (7 * i) % 16;
      }
      const sum = (A + (F >>> 0) + K[i] + M[g]) >>> 0;
      const s = S[(i >> 4) * 4 + (i % 4)];
      const rotated = ((sum << s) | (sum >>> (32 - s))) >>> 0;
      const nextB = (B + rotated) >>> 0;
      A = D;
      D = C;
      C = B;
      B = nextB;
    }
    a0 = (a0 + A) >>> 0;
    b0 = (b0 + B) >>> 0;
    c0 = (c0 + C) >>> 0;
    d0 = (d0 + D) >>> 0;
  }
  const out = new Uint8Array(16);
  const words = [a0, b0, c0, d0];
  for (let i = 0; i < 4; i += 1) {
    const w = words[i];
    out[i * 4] = w & 0xff;
    out[i * 4 + 1] = (w >>> 8) & 0xff;
    out[i * 4 + 2] = (w >>> 16) & 0xff;
    out[i * 4 + 3] = (w >>> 24) & 0xff;
  }
  return toHex(out);
}

function sha256Hex(input: string): string {
  const K = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
  ];
  const bytes = asciiBytes(input);
  const bitLen = bytes.length * 8;
  const paddedLen = (((bytes.length + 9 + 63) >> 6) << 6);
  const padded = new Uint8Array(paddedLen);
  padded.set(bytes);
  padded[bytes.length] = 0x80;
  const view = new DataView(padded.buffer);
  view.setUint32(paddedLen - 8, Math.floor(bitLen / 0x100000000));
  view.setUint32(paddedLen - 4, bitLen >>> 0);
  const H = new Uint32Array([
    0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
  ]);
  const w = new Uint32Array(64);
  const rotr = (x: number, n: number) => (x >>> n) | (x << (32 - n));
  for (let off = 0; off < paddedLen; off += 64) {
    for (let i = 0; i < 16; i += 1) w[i] = view.getUint32(off + i * 4);
    for (let i = 16; i < 64; i += 1) {
      const s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
      const s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
    }
    let a = H[0];
    let b = H[1];
    let c = H[2];
    let d = H[3];
    let e = H[4];
    let f = H[5];
    let g = H[6];
    let h = H[7];
    for (let i = 0; i < 64; i += 1) {
      const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      const ch = (e & f) ^ (~e & g);
      const temp1 = (h + S1 + ch + K[i] + w[i]) >>> 0;
      const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const temp2 = (S0 + maj) >>> 0;
      h = g;
      g = f;
      f = e;
      e = (d + temp1) >>> 0;
      d = c;
      c = b;
      b = a;
      a = (temp1 + temp2) >>> 0;
    }
    H[0] = (H[0] + a) >>> 0;
    H[1] = (H[1] + b) >>> 0;
    H[2] = (H[2] + c) >>> 0;
    H[3] = (H[3] + d) >>> 0;
    H[4] = (H[4] + e) >>> 0;
    H[5] = (H[5] + f) >>> 0;
    H[6] = (H[6] + g) >>> 0;
    H[7] = (H[7] + h) >>> 0;
  }
  let out = "";
  for (let i = 0; i < 8; i += 1) out += wordToHex(H[i]);
  return out;
}

export function deviceIds(mac: string): { sn: string; deviceId: string; deviceId2: string } {
  const sn = md5Hex(mac).toUpperCase().slice(0, 13);
  const deviceId = sha256Hex(mac).toUpperCase();
  const deviceId2 = sha256Hex(mac + sn).toUpperCase();
  return { sn, deviceId, deviceId2 };
}

function buildQuery(params: Record<string, string>): string {
  return Object.keys(params)
    .map((key) => `${encodeURIComponent(key)}=${encodeURIComponent(params[key])}`)
    .join("&");
}

async function portalCall(
  portal: StalkerPortal,
  mac: string,
  token: string | null,
  params: Record<string, string>
): Promise<any> {
  const query = buildQuery({ JsHttpRequest: "1-xml", ...params });
  const url = `${portal.apiUrl}?${query}`;
  let status = 0;
  let body = "";
  try {
    const result = await fetchTextWithRetry(url, {
      headers: stalkerHeaders(portal, mac, token),
      timeoutMs: STALKER_TIMEOUT_MS,
    });
    status = result.status;
    if (!result.ok) throw new StalkerError(`Portal request failed: HTTP ${result.status}`);
    body = result.text.trim();
  } catch (error: any) {
    if (error instanceof StalkerError) throw error;
    if (error?.name === "AbortError") throw new StalkerError("Portal request timed out");
    throw new StalkerError(
      `Portal request failed: ${error?.message || `HTTP ${status || "network error"}`}`
    );
  }
  if (!body) throw new StalkerError("Portal returned an empty response");
  let payload: any;
  try {
    payload = JSON.parse(body);
  } catch {
    throw new StalkerError("Portal returned a non-JSON response");
  }
  if (payload && typeof payload === "object" && "js" in payload) return payload.js;
  return payload;
}

export async function handshake(portal: StalkerPortal, mac: string): Promise<string> {
  const payload = await portalCall(portal, mac, null, {
    type: "stb",
    action: "handshake",
    token: "",
    prehash: "0",
  });
  const token = payload && typeof payload === "object" ? payload.token : null;
  if (!token) {
    throw new StalkerError("Portal did not return an auth token (is this a Stalker/MAG portal?)");
  }
  return String(token);
}

export async function getProfile(
  portal: StalkerPortal,
  mac: string,
  token: string
): Promise<JsonDict> {
  const { sn, deviceId, deviceId2 } = deviceIds(mac);
  const profile = await portalCall(portal, mac, token, {
    type: "stb",
    action: "get_profile",
    hd: "1",
    ver: STB_VER,
    num_banks: "2",
    sn,
    stb_type: "MAG250",
    client_type: "STB",
    image_version: "218",
    video_out: "hdmi",
    device_id: deviceId,
    device_id2: deviceId2,
    signature: "",
    auth_second_step: "1",
    hw_version: "1.7-BD-00",
    not_valid_token: "0",
  });
  if (!profile || typeof profile !== "object" || Array.isArray(profile) || !Object.keys(profile).length) {
    throw new StalkerError("Portal rejected the MAC address or returned an empty profile");
  }
  if (String(profile.blocked ?? "0") === "1") {
    throw new StalkerError("This MAC address is blocked on the portal");
  }
  const identity = profile.id || profile.mac || profile.status || profile.expire;
  if (!identity) {
    throw new StalkerError("Portal rejected the MAC address (empty profile identity)");
  }
  return profile as JsonDict;
}

const tokenCache = new Map<string, { token: string; expiresAt: number }>();

export async function getToken(portal: StalkerPortal, mac: string, force = false): Promise<string> {
  const key = `${portal.apiUrl}|${mac}`;
  const now = Date.now();
  const cached = tokenCache.get(key);
  if (cached && !force && now < cached.expiresAt) return cached.token;
  const token = await handshake(portal, mac);
  tokenCache.set(key, { token, expiresAt: now + TOKEN_TTL_MS });
  return token;
}

function asInt(value: any, fallback = -1): number {
  if (typeof value === "number" && Number.isFinite(value)) return Math.trunc(value);
  const parsed = parseInt(String(value), 10);
  return Number.isNaN(parsed) ? fallback : parsed;
}

function extractItems(payload: any): { items: JsonDict[]; meta: JsonDict | null } {
  if (Array.isArray(payload)) {
    return { items: payload.filter((item) => item && typeof item === "object"), meta: null };
  }
  if (payload && typeof payload === "object") {
    for (const key of ["data", "results", "channels", "items"]) {
      const value = (payload as JsonDict)[key];
      if (Array.isArray(value)) {
        return { items: value.filter((item) => item && typeof item === "object"), meta: payload };
      }
      if (value && typeof value === "object") {
        const nested = extractItems(value);
        if (nested.items.length) return { items: nested.items, meta: nested.meta || payload };
      }
    }
    return { items: [], meta: payload };
  }
  return { items: [], meta: null };
}

async function categories(
  portal: StalkerPortal,
  mac: string,
  token: string,
  stype: string,
  action: string
): Promise<Record<string, string>> {
  const payload = await portalCall(portal, mac, token, { type: stype, action });
  let items = extractItems(payload).items;
  if (!items.length && payload && typeof payload === "object" && !Array.isArray(payload)) {
    items = Object.values(payload).filter(
      (value): value is JsonDict =>
        Boolean(value) && typeof value === "object" && "title" in (value as JsonDict)
    );
  }
  const result: Record<string, string> = {};
  for (const item of items) {
    if (item.id !== undefined && item.id !== null) {
      result[String(item.id)] = String(item.title || item.name || "");
    }
  }
  return result;
}

async function pagedList(
  portal: StalkerPortal,
  mac: string,
  token: string,
  stype: string,
  action: string,
  extra?: Record<string, string>
): Promise<JsonDict[]> {
  const collected: JsonDict[] = [];
  let page = 1;
  while (page <= MAX_PAGES) {
    const params: Record<string, string> = {
      type: stype,
      action,
      category: "*",
      p: String(page),
      sortby: "added",
      fav: "0",
      ...(extra || {}),
    };
    const payload = await portalCall(portal, mac, token, params);
    const { items, meta } = extractItems(payload);
    if (!items.length) break;
    collected.push(...items);
    const total = meta ? asInt(meta.total_items, -1) : -1;
    const perPage = meta ? asInt(meta.max_page_items, -1) : -1;
    if (total > 0 && collected.length >= total) break;
    if (perPage > 0 && items.length < perPage) break;
    if (total <= 0) break;
    page += 1;
  }
  return collected;
}

async function liveItems(portal: StalkerPortal, mac: string, token: string): Promise<JsonDict[]> {
  const payload = await portalCall(portal, mac, token, {
    type: "itv",
    action: "get_all_channels",
  });
  const { items, meta } = extractItems(payload);
  const total = meta ? asInt(meta.total_items, -1) : -1;
  if (!items.length || (total > 0 && total > items.length)) {
    return pagedList(portal, mac, token, "itv", "get_ordered_list");
  }
  return items;
}

function mapItem(
  portal: StalkerPortal,
  item: JsonDict,
  kind: "live" | "vod" | "series",
  genres: Record<string, string>,
  seen: Record<string, number>
): StalkerChannel | null {
  let rawId = item.id;
  if (rawId === undefined || rawId === null) {
    rawId = kind === "series" ? item.series_id : item.stream_id;
  }
  if (rawId === undefined || rawId === null) rawId = item.cmd || item.name;
  if (rawId === undefined || rawId === null) return null;
  let baseId = `stalker-${kind}-${String(rawId)}`;
  // Strip characters that could make ids ambiguous/unsafe.
  baseId = baseId.replace(/\s+/g, "-").slice(0, 160);
  const count = seen[baseId] || 0;
  seen[baseId] = count + 1;
  const channelId = count === 0 ? baseId : `${baseId}-${count}`;
  const name = String(item.name || item.title || item.o_name || "Unknown");
  const genreKey = String(item.tv_genre_id || item.category_id || item.genre_id || "");
  const logo = item.logo || item.screenshot_uri || item.cover || item.tv_icon;
  let logoStr: string | null = null;
  if (logo) {
    logoStr = String(logo);
    if (logoStr.startsWith("/")) logoStr = portal.root + logoStr;
    else if (!/^https?:\/\//i.test(logoStr)) logoStr = `${portal.root}/${logoStr}`;
  }
  const channel: StalkerChannel = {
    id: channelId,
    name,
    url: "",
    logo: logoStr,
    group: genres[genreKey] || null,
    tvg_id: item.xmltv_id || item.epg_channel_id || null,
    kind,
    stalker: true,
  };
  if (kind !== "series" && item.cmd) channel.cmd = String(item.cmd);
  return channel;
}

export async function loadStalker(
  portalRaw: string,
  macRaw: string,
  onProgress?: ProgressFn
): Promise<StalkerLoadResult> {
  const mac = normalizeMac(macRaw);
  const portal = normalizePortal(portalRaw);
  onProgress?.("STALKER_STEP", "handshake");
  const token = await getToken(portal, mac, true);
  onProgress?.("STALKER_STEP", "profile");
  const profile = await getProfile(portal, mac, token);

  const account: Record<string, unknown> = {};
  try {
    const accountInfo = await portalCall(portal, mac, token, {
      type: "account_info",
      action: "get_main_info",
    });
    if (accountInfo && typeof accountInfo === "object" && !Array.isArray(accountInfo)) {
      for (const key of ["status", "expire", "tariff_plan", "phone", "ls"]) {
        if (key in accountInfo) account[key] = accountInfo[key];
      }
    }
  } catch {
    // Account info is optional on many portals.
  }
  if (!Object.keys(account).length) {
    for (const key of ["status", "expire", "tariff_plan", "phone", "ls"]) {
      if (key in profile) account[key] = profile[key];
    }
  }

  const warnings: string[] = [];
  const channels: StalkerChannel[] = [];
  const seen: Record<string, number> = {};

  try {
    onProgress?.("STALKER_STEP", "live");
    const liveGenres = await categories(portal, mac, token, "itv", "get_genres");
    for (const item of await liveItems(portal, mac, token)) {
      const channel = mapItem(portal, item, "live", liveGenres, seen);
      if (channel) channels.push(channel);
    }
  } catch (error: any) {
    warnings.push(`live: ${error?.message || error}`);
  }

  try {
    onProgress?.("STALKER_STEP", "vod");
    const vodGenres = await categories(portal, mac, token, "vod", "get_categories");
    for (const item of await pagedList(portal, mac, token, "vod", "get_ordered_list")) {
      const channel = mapItem(portal, item, "vod", vodGenres, seen);
      if (channel) channels.push(channel);
    }
  } catch (error: any) {
    warnings.push(`vod: ${error?.message || error}`);
  }

  try {
    onProgress?.("STALKER_STEP", "series");
    const seriesGenres = await categories(portal, mac, token, "series", "get_categories");
    for (const item of await pagedList(portal, mac, token, "series", "get_ordered_list")) {
      const channel = mapItem(portal, item, "series", seriesGenres, seen);
      if (channel) channels.push(channel);
    }
  } catch (error: any) {
    warnings.push(`series: ${error?.message || error}`);
  }

  const sourceId = `local-stalker-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
  onProgress?.("STALKER_DONE", `channels=${channels.length}`);
  return {
    sourceId,
    portal: portal.root,
    mac,
    count: channels.length,
    channels,
    account,
    warnings,
  };
}

export async function resolveStalkerLink(
  portalRaw: string,
  macRaw: string,
  kind: string,
  cmd: string
): Promise<string> {
  const mac = normalizeMac(macRaw);
  const portal = normalizePortal(portalRaw);
  if (kind !== "live" && kind !== "vod" && kind !== "series") {
    throw new StalkerError("Invalid channel kind");
  }
  if (typeof cmd !== "string" || !cmd.trim() || cmd.length > 4096) {
    throw new StalkerError("Invalid channel command");
  }
  const stype = kind === "live" ? "itv" : kind === "vod" ? "vod" : "series";
  let lastError: unknown = null;
  for (let attempt = 0; attempt < 2; attempt += 1) {
    let payload: any;
    try {
      const token = await getToken(portal, mac, attempt === 1);
      payload = await portalCall(portal, mac, token, {
        type: stype,
        action: "create_link",
        cmd: cmd.trim(),
        series: "",
        forced_storage: "",
        disable_ad: "0",
        download: "0",
        force_ch_link_check: "0",
      });
    } catch (error) {
      lastError = error;
      continue;
    }
    let link: any = null;
    if (payload && typeof payload === "object") {
      link = payload.cmd || payload.url || payload.link;
    } else if (typeof payload === "string") {
      link = payload;
    }
    if (!link) {
      lastError = new StalkerError("Portal did not return a playable link");
      continue;
    }
    const linkStr = String(link).trim().replace(LINK_PREFIX_RE, "").trim();
    if (!/^https?:\/\//i.test(linkStr)) {
      throw new StalkerError("Portal returned a link with an unsupported scheme");
    }
    return linkStr;
  }
  if (lastError instanceof StalkerError) throw lastError;
  throw new StalkerError("Could not resolve the stream link");
}
