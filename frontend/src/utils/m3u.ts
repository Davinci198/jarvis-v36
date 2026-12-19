// Local M3U parser (subset of backend/m3u.py) so M3U playlists load directly
// in the app without requiring the JARVIS backend server.

export type ParsedM3UChannel = {
  id: string;
  name: string;
  url: string;
  logo: string | null;
  group: string | null;
  tvg_id: string | null;
  kind: "live" | "vod" | "series";
};

const EXTINF_PREFIX = "#EXTINF:";
const ATTR_RE = /([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"/g;
const SERIES_RE = /\b(?:series|serial|tv[ -]?shows?|shows?)\b/i;
const VOD_RE = /\b(?:vod|movies?|films?|cinema)\b/i;
const VOD_EXT_RE = /\.(?:mp4|mkv|avi|mov|webm|m4v)$/i;
const DURATION_RE = /^\s*-?\d+(?:\.\d+)?\b/;

function splitExtinf(line: string): [string, string] {
  const body = line.slice(EXTINF_PREFIX.length);
  let inQuotes = false;
  for (let index = 0; index < body.length; index += 1) {
    const char = body[index];
    if (char === '"') {
      inQuotes = !inQuotes;
    } else if (char === "," && !inQuotes) {
      const left = body.slice(0, index).replace(DURATION_RE, "");
      return [left, body.slice(index + 1).trim()];
    }
  }
  return [body.replace(DURATION_RE, ""), ""];
}

export function detectKind(group: string, url: string): "live" | "vod" | "series" {
  if (SERIES_RE.test(group || "")) return "series";
  if (VOD_RE.test(group || "")) return "vod";
  const path = (url || "").split(/[?#]/)[0].toLowerCase();
  if (VOD_EXT_RE.test(path)) return "vod";
  return "live";
}

// Two independent 32-bit FNV-1a hashes -> 16 hex chars, deterministic across runs.
function stableHash16(input: string): string {
  let h1 = 0x811c9dc5;
  let h2 = 0x9e3779b9;
  for (let i = 0; i < input.length; i += 1) {
    const code = input.charCodeAt(i);
    h1 ^= code;
    h1 = Math.imul(h1, 0x01000193);
    h2 ^= code;
    h2 = Math.imul(h2, 0x85ebca6b);
  }
  return ((h1 >>> 0).toString(16).padStart(8, "0") + (h2 >>> 0).toString(16).padStart(8, "0"));
}

function stableId(
  tvgId: string | null | undefined,
  name: string,
  url: string,
  seen: Record<string, number>
): string {
  const digest = stableHash16(`${tvgId || ""}|${name}|${url}`);
  const count = seen[digest] || 0;
  seen[digest] = count + 1;
  return count === 0 ? digest : `${digest}-${count}`;
}

type Draft = {
  name: string;
  logo: string | null;
  group: string | null;
  tvg_id: string | null;
};

export function parseM3U(content: string): ParsedM3UChannel[] {
  const channels: ParsedM3UChannel[] = [];
  let current: Draft | null = null;
  let pendingGroup: string | null = null;
  const seen: Record<string, number> = {};
  const lines = (content || "").split(/\r?\n/);

  for (const raw of lines) {
    const line = raw.trim().replace(/^\uFEFF/, "");
    if (!line) continue;
    const upper = line.toUpperCase();
    if (upper.startsWith(EXTINF_PREFIX)) {
      const [attrsText, name] = splitExtinf(line);
      const attrs: Record<string, string> = {};
      ATTR_RE.lastIndex = 0;
      let match: RegExpExecArray | null = ATTR_RE.exec(attrsText);
      while (match) {
        attrs[match[1]] = match[2];
        match = ATTR_RE.exec(attrsText);
      }
      current = {
        name: name || attrs["tvg-name"] || "Unknown",
        logo: attrs["tvg-logo"] || attrs.logo || null,
        group: attrs["group-title"] || pendingGroup || null,
        tvg_id: attrs["tvg-id"] || null,
      };
      pendingGroup = null;
    } else if (upper.startsWith("#EXTGRP:")) {
      const group = line.slice(line.indexOf(":") + 1).trim() || null;
      if (current && !current.group) {
        current.group = group;
      } else {
        pendingGroup = group;
      }
    } else if (line.startsWith("#")) {
      if (upper.startsWith("#EXTINF")) current = null;
    } else {
      if (!current) continue;
      const url = line;
      const group = current.group || pendingGroup || null;
      const channel: ParsedM3UChannel = {
        id: stableId(current.tvg_id, current.name, url, seen),
        name: current.name,
        url,
        logo: current.logo || null,
        group,
        tvg_id: current.tvg_id || null,
        kind: detectKind(group || "", url),
      };
      channels.push(channel);
      current = null;
      pendingGroup = null;
    }
  }
  return channels;
}
