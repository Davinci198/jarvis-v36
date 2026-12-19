import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import AsyncStorage from "@react-native-async-storage/async-storage";
import * as SecureStore from "expo-secure-store";
import { log, safeUrl } from "@/src/utils/log";
import { fetchTextWithRetry } from "@/src/utils/http";
import { parseM3U } from "@/src/utils/m3u";
import {
  STALKER_UA,
  detectMacFromUrl,
  loadStalker as loadStalkerDirect,
  normalizeMac,
  resolveStalkerLink,
} from "@/src/utils/stalker";
import { loadXtreamDirect } from "@/src/utils/xtream";

export type Channel = {
  id: string;
  name: string;
  url: string;
  logo?: string | null;
  group?: string | null;
  tvg_id?: string | null;
  kind: "live" | "vod" | "series";
  stream_id?: number | string;
  series_id?: number | string;
  cmd?: string;
  stalker?: boolean;
};

export type SourceConfig =
  | { type: "m3u_url"; url: string; mac?: string; sourceId: string }
  | { type: "m3u_file"; url: string; sourceId: string }
  | {
      type: "xtream";
      host: string;
      username: string;
      password: string;
      sourceId: string;
    }
  | { type: "stalker"; portal: string; mac: string; sourceId: string };

const STORAGE_KEYS = {
  sourceSecure: "jarvis.source.v2",
  sourceLegacy: "@jarvis/source",
  channels: "@jarvis/channels",
  favorites: "@jarvis/favorites",
  legacyBackend: "@jarvis/backend",
};

// Xtream channel URLs embed user/password. In memory we keep them playable,
// but on disk (AsyncStorage) those two path segments are replaced with tokens;
// the real credentials live encrypted in SecureStore (source).
const XTREAM_USER_TOKEN = "__JARVIS_XTREAM_USER__";
const XTREAM_PASS_TOKEN = "__JARVIS_XTREAM_PASS__";
const XTREAM_URL_RE = /^(.+?\/(?:live|movie|series)\/)([^/]+)\/([^/]+)(\/.*)$/;

function redactXtreamChannels(source: SourceConfig | null, channels: Channel[]): Channel[] {
  if (!source || source.type !== "xtream") return channels;
  return channels.map((channel) => {
    const match = channel.url ? channel.url.match(XTREAM_URL_RE) : null;
    if (!match) return channel;
    return {
      ...channel,
      url: `${match[1]}${XTREAM_USER_TOKEN}/${XTREAM_PASS_TOKEN}${match[4]}`,
    };
  });
}

function restoreXtreamChannels(source: SourceConfig | null, channels: Channel[]): Channel[] {
  if (!source || source.type !== "xtream") return channels;
  const user = encodeURIComponent(source.username);
  const pass = encodeURIComponent(source.password);
  return channels.map((channel) => {
    if (!channel.url || !channel.url.includes(XTREAM_USER_TOKEN)) return channel;
    return {
      ...channel,
      url: channel.url
        .replace(XTREAM_USER_TOKEN, user)
        .replace(XTREAM_PASS_TOKEN, pass),
    };
  });
}

const DIRECT_M3U_MAX_CHARS = 25 * 1024 * 1024;

function localSourceId(prefix: string): string {
  return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

function maskMac(mac?: string | null): string {
  if (!mac) return "(none)";
  return `${mac.slice(0, 8)}:…:${mac.slice(-5)}`;
}

function magHeadersForUrl(url: string, mac: string): Record<string, string> {
  try {
    const parsed = new URL(url);
    const origin = `${parsed.protocol}//${parsed.host}`;
    return {
      "User-Agent": STALKER_UA,
      Referer: `${origin}/c/`,
      "X-User-Agent": "Model: MAG250; Link: WiFi",
      Cookie: `mac=${mac.toUpperCase()}; stb_lang=en; timezone=Europe/Bucharest`,
    };
  } catch {
    return {};
  }
}

async function fetchM3UDirect(url: string, mac?: string): Promise<string> {
  const effectiveMac = mac ? normalizeMac(mac) : detectMacFromUrl(url);
  try {
    const headers: Record<string, string> = { Accept: "*/*" };
    if (effectiveMac) Object.assign(headers, magHeadersForUrl(url, effectiveMac));
    log.info(
      "M3U_DIRECT_REQ",
      `url=${safeUrl(url)}`,
      `mac=${effectiveMac ? maskMac(effectiveMac) : "none"}`,
      `detected=${String(!mac && Boolean(effectiveMac))}`
    );
    const result = await fetchTextWithRetry(url, { headers, timeoutMs: 90000 });
    const text = result.text;
    log.info("M3U_DIRECT_RES", `status=${result.status}`, `chars=${text.length}`);
    if (!result.ok) {
      const lowerUrl = url.toLowerCase();
      if (lowerUrl.includes("get.php") && (result.status === 454 || result.status === 512)) {
        throw new Error(
          `Playlist-ul a răspuns HTTP ${result.status}. Linkul get.php cere MAC sau autentificare — ` +
            "completează câmpul MAC (M3U cu MAC) sau folosește modul STALKER MAC."
        );
      }
      throw new Error(`Playlist-ul a răspuns HTTP ${result.status}. Verifică linkul M3U.`);
    }
    if (text.length > DIRECT_M3U_MAX_CHARS) {
      throw new Error("Playlist-ul M3U este prea mare pentru aplicație.");
    }
    if (!/#EXTINF:/i.test(text)) {
      const looksHtml = /<html|<!doctype/i.test(text.slice(0, 500));
      throw new Error(
        looksHtml
          ? "URL-ul a returnat o pagină HTML, nu un playlist M3U. Verifică linkul."
          : "Răspunsul nu pare a fi un playlist M3U (#EXTINF lipsește)."
      );
    }
    return text;
  } catch (error: any) {
    if (error?.name === "AbortError") {
      log.error("M3U_DIRECT_TIMEOUT", safeUrl(url));
      throw new Error("Descărcarea playlist-ului a durat prea mult — verifică linkul.");
    }
    if (error instanceof TypeError && /network request failed/i.test(error.message || "")) {
      log.error("M3U_DIRECT_NET_ERR", safeUrl(url), error);
      throw new Error("Nu mă pot conecta la URL-ul playlist-ului — verifică linkul și conexiunea.");
    }
    log.error("M3U_DIRECT_ERR", safeUrl(url), error);
    throw error;
  }
}

type IPTVContextType = {
  source: SourceConfig | null;
  channels: Channel[];
  favorites: string[];
  loading: boolean;
  loadError: string | null;
  loadM3UUrl: (url: string, mac?: string) => Promise<void>;
  loadXtream: (host: string, username: string, password: string) => Promise<void>;
  loadStalker: (portal: string, mac: string) => Promise<void>;
  loadM3URaw: (content: string) => Promise<void>;
  resolveStreamUrl: (channel: Channel) => Promise<string>;
  clearSource: () => Promise<void>;
  toggleFavorite: (channelId: string) => void;
  isFavorite: (channelId: string) => boolean;
  setActiveChannel: (c: Channel | null) => void;
  activeChannel: Channel | null;
};

const IPTVContext = createContext<IPTVContextType | null>(null);

function parseJson<T>(raw: string | null, fallback: T): T {
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export function IPTVProvider({ children }: { children: React.ReactNode }) {
  const [source, setSource] = useState<SourceConfig | null>(null);
  const [channels, setChannels] = useState<Channel[]>([]);
  const [favorites, setFavorites] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeChannel, setActiveChannel] = useState<Channel | null>(null);

  // Hydrate: source (with credentials) from SecureStore, everything else from AsyncStorage.
  useEffect(() => {
    let mounted = true;
    const startedAt = Date.now();
    log.info("HYDRATE_START", "mode=standalone");
    (async () => {
      try {
        // Remove legacy SERVER URL left by older builds so it can never interfere.
        AsyncStorage.removeItem(STORAGE_KEYS.legacyBackend).catch(() => {});
        const [channelsRaw, favoritesRaw, secureSource, legacySource] = await Promise.all([
          AsyncStorage.getItem(STORAGE_KEYS.channels),
          AsyncStorage.getItem(STORAGE_KEYS.favorites),
          SecureStore.getItemAsync(STORAGE_KEYS.sourceSecure).catch(() => null),
          AsyncStorage.getItem(STORAGE_KEYS.sourceLegacy),
        ]);
        if (!mounted) return;
        log.info(
          "HYDRATE_READ",
          `channelsBytes=${channelsRaw ? channelsRaw.length : 0}`,
          `secureSource=${secureSource ? "yes" : "no"}`,
          `legacySource=${legacySource ? "yes" : "no"}`,
          `ms=${Date.now() - startedAt}`
        );
        const loadedFavorites = parseJson<string[]>(favoritesRaw, []);
        if (Array.isArray(loadedFavorites)) setFavorites(loadedFavorites);

        let sourceRaw = secureSource;
        if (!sourceRaw && legacySource) {
          // Migrate the old plaintext AsyncStorage source into SecureStore.
          sourceRaw = legacySource;
          await SecureStore.setItemAsync(STORAGE_KEYS.sourceSecure, legacySource).catch(() => {});
          await AsyncStorage.removeItem(STORAGE_KEYS.sourceLegacy).catch(() => {});
        }
        const parsedSource = parseJson<SourceConfig | null>(sourceRaw, null);
        const loadedSource =
          parsedSource && typeof parsedSource === "object" && "type" in parsedSource
            ? parsedSource
            : null;
        if (loadedSource) setSource(loadedSource);

        const storedChannels = parseJson<Channel[]>(channelsRaw, []);
        const loadedChannels = Array.isArray(storedChannels) ? storedChannels : [];
        const restoredChannels = restoreXtreamChannels(loadedSource, loadedChannels);
        setChannels(restoredChannels);
        log.info(
          "HYDRATE_DONE",
          `source=${loadedSource ? loadedSource.type : "none"}`,
          `channels=${restoredChannels.length}`,
          `favorites=${Array.isArray(loadedFavorites) ? loadedFavorites.length : 0}`,
          `ms=${Date.now() - startedAt}`
        );
        if (loadedSource?.type === "xtream" && channelsRaw) {
          // Rewrite any legacy plaintext credentials out of AsyncStorage.
          AsyncStorage.setItem(
            STORAGE_KEYS.channels,
            JSON.stringify(redactXtreamChannels(loadedSource, loadedChannels))
          ).catch(() => {});
        }
      } catch (error) {
        log.error("HYDRATE_ERR", "hydrate error", error);
      }
    })();
    return () => {
      mounted = false;
    };
  }, []);

  const persistSource = useCallback(async (next: SourceConfig | null) => {
    try {
      if (next) await SecureStore.setItemAsync(STORAGE_KEYS.sourceSecure, JSON.stringify(next));
      else await SecureStore.deleteItemAsync(STORAGE_KEYS.sourceSecure);
    } catch (error) {
      console.warn("persist source error", error);
    }
    await AsyncStorage.removeItem(STORAGE_KEYS.sourceLegacy).catch(() => {});
  }, []);

  const persistChannels = useCallback(async (next: Channel[], forSource: SourceConfig | null) => {
    try {
      await AsyncStorage.setItem(
        STORAGE_KEYS.channels,
        JSON.stringify(redactXtreamChannels(forSource, next))
      );
    } catch (error) {
      // Large playlists can exceed AsyncStorage limits; keep the in-memory copy.
      log.warn("PERSIST_CHANNELS_ERR", `count=${next.length}`, error);
    }
  }, []);

  const applyLoaded = useCallback(
    async (nextChannels: Channel[], nextSource: SourceConfig) => {
      log.info(
        "APPLY_LOADED",
        `source=${nextSource.type}`,
        `channels=${nextChannels.length}`,
        `sourceId=${nextSource.sourceId}`
      );
      setChannels(nextChannels);
      setSource(nextSource);
      setActiveChannel(null);
      await Promise.all([persistChannels(nextChannels, nextSource), persistSource(nextSource)]);
      log.info("APPLY_LOADED_DONE", `source=${nextSource.type}`, `channels=${nextChannels.length}`);
    },
    [persistChannels, persistSource]
  );

  const loadM3UUrl = useCallback(
    async (url: string, mac?: string) => {
      const effectiveMac = mac ? normalizeMac(mac) : detectMacFromUrl(url);
      log.info(
        "LOAD_M3U_URL_START",
        `url=${safeUrl(url)}`,
        `mac=${maskMac(effectiveMac)}`,
        `source=direct`
      );
      setLoading(true);
      setLoadError(null);
      try {
        log.info("LOAD_M3U_URL_SOURCE", "direct (on-device, no server)");
        const content = await fetchM3UDirect(url, effectiveMac || undefined);
        const nextChannels = parseM3U(content) as Channel[];
        if (nextChannels.length === 0) {
          throw new Error("Playlist-ul M3U nu conține niciun canal.");
        }
        const sourceId = localSourceId("local-m3u");
        log.info("LOAD_M3U_URL_OK", `channels=${nextChannels.length}`, `sourceId=${sourceId}`);
        await applyLoaded(nextChannels, {
          type: "m3u_url",
          url,
          ...(effectiveMac ? { mac: effectiveMac } : {}),
          sourceId,
        });
      } catch (error: any) {
        const message = error?.message || "Failed to load playlist";
        log.error("LOAD_M3U_URL_ERR", message, error);
        setLoadError(message);
        throw error;
      } finally {
        setLoading(false);
      }
    },
    [applyLoaded]
  );

  const loadM3URaw = useCallback(
    async (content: string) => {
      log.info("LOAD_M3U_RAW_START", `chars=${content.length}`);
      setLoading(true);
      setLoadError(null);
      try {
        // Local file parsing runs fully on-device.
        const nextChannels = parseM3U(content) as Channel[];
        if (nextChannels.length === 0) {
          throw new Error("Fișierul nu conține canale M3U valide (#EXTINF + URL).");
        }
        const sourceId = localSourceId("local-file");
        log.info("LOAD_M3U_RAW_OK", `channels=${nextChannels.length}`, `sourceId=${sourceId}`);
        await applyLoaded(nextChannels, {
          type: "m3u_file",
          url: "local-file",
          sourceId,
        });
      } catch (error: any) {
        const message = error?.message || "Failed to parse file";
        log.error("LOAD_M3U_RAW_ERR", message, error);
        setLoadError(message);
        throw error;
      } finally {
        setLoading(false);
      }
    },
    [applyLoaded]
  );

  const loadXtream = useCallback(
    async (host: string, username: string, password: string) => {
      log.info("LOAD_XTREAM_START", `host=${safeUrl(host)}`, `user=${username}`, `source=direct`);
      setLoading(true);
      setLoadError(null);
      try {
        const data = await loadXtreamDirect(host, username, password, (event, detail) =>
          log.info(event, detail || "")
        );
        const nextChannels = data.channels as Channel[];
        log.info("LOAD_XTREAM_OK", `channels=${nextChannels.length}`, `sourceId=${data.sourceId}`);
        await applyLoaded(nextChannels, {
          type: "xtream",
          host,
          username,
          password,
          sourceId: data.sourceId,
        });
      } catch (error: any) {
        const message = error?.message || "Failed to load Xtream";
        log.error("LOAD_XTREAM_ERR", message, error);
        setLoadError(message);
        throw error;
      } finally {
        setLoading(false);
      }
    },
    [applyLoaded]
  );

  const loadStalker = useCallback(
    async (portal: string, mac: string) => {
      log.info("LOAD_STALKER_START", `portal=${safeUrl(portal)}`, `mac=${maskMac(mac)}`, `source=direct`);
      setLoading(true);
      setLoadError(null);
      try {
        const data = await loadStalkerDirect(portal, mac, (event, detail) =>
          log.info(event, detail || "")
        );
        const nextChannels = data.channels as Channel[];
        log.info(
          "LOAD_STALKER_RESP",
          `channels=${nextChannels.length}`,
          `sourceId=${data.sourceId}`,
          `warnings=${JSON.stringify(data.warnings || [])}`
        );
        if (nextChannels.length === 0) {
          const warnings = Array.isArray(data.warnings) ? data.warnings : [];
          throw new Error(
            warnings.length
              ? `Portalul nu a returnat canale: ${warnings[0]}`
              : "Portalul nu a returnat niciun canal pentru acest MAC."
          );
        }
        await applyLoaded(nextChannels, {
          type: "stalker",
          portal: data.portal || portal,
          mac: data.mac || mac,
          sourceId: data.sourceId,
        });
      } catch (error: any) {
        const message = error?.message || "Failed to load Stalker portal";
        log.error("LOAD_STALKER_ERR", message, error);
        setLoadError(message);
        throw error;
      } finally {
        setLoading(false);
      }
    },
    [applyLoaded]
  );

  const resolveStreamUrl = useCallback(
    async (channel: Channel): Promise<string> => {
      log.info(
        "RESOLVE_STREAM",
        `name=${channel.name}`,
        `kind=${channel.kind}`,
        `hasUrl=${String(Boolean(channel.url))}`,
        `stalker=${String(Boolean(channel.stalker))}`
      );
      if (channel.url) {
        log.info("RESOLVE_STREAM_DIRECT", safeUrl(channel.url));
        return channel.url;
      }
      if (channel.stalker && channel.cmd) {
        if (!source || source.type !== "stalker") {
          throw new Error("Sursa Stalker nu este activă — reîncarcă portalul din SRC.");
        }
        const url = await resolveStalkerLink(source.portal, source.mac, channel.kind, channel.cmd);
        if (!url) throw new Error("Portalul nu a returnat un link de redare.");
        log.info("RESOLVE_STREAM_OK", safeUrl(url));
        return url;
      }
      if (channel.kind === "series") {
        throw new Error("Seriile nu au episoade încă — alege un canal Live sau VOD.");
      }
      throw new Error("Canalul nu are un stream valid.");
    },
    [source]
  );

  const clearSource = useCallback(async () => {
    log.info("CLEAR_SOURCE", `previous=${source ? source.type : "none"}`);
    setSource(null);
    setChannels([]);
    setActiveChannel(null);
    await Promise.all([
      persistSource(null),
      AsyncStorage.removeItem(STORAGE_KEYS.channels).catch(() => {}),
    ]);
  }, [persistSource, source]);

  const toggleFavorite = useCallback((id: string) => {
    setFavorites((prev) => {
      const next = prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id];
      AsyncStorage.setItem(STORAGE_KEYS.favorites, JSON.stringify(next)).catch(() => {});
      return next;
    });
  }, []);

  const isFavorite = useCallback((id: string) => favorites.includes(id), [favorites]);

  const value = useMemo<IPTVContextType>(
    () => ({
      source,
      channels,
      favorites,
      loading,
      loadError,
      loadM3UUrl,
      loadM3URaw,
      loadXtream,
      loadStalker,
      resolveStreamUrl,
      clearSource,
      toggleFavorite,
      isFavorite,
      activeChannel,
      setActiveChannel,
    }),
    [
      source,
      channels,
      favorites,
      loading,
      loadError,
      loadM3UUrl,
      loadM3URaw,
      loadXtream,
      loadStalker,
      resolveStreamUrl,
      clearSource,
      toggleFavorite,
      isFavorite,
      activeChannel,
    ]
  );

  return <IPTVContext.Provider value={value}>{children}</IPTVContext.Provider>;
}

export function useIPTV() {
  const ctx = useContext(IPTVContext);
  if (!ctx) throw new Error("useIPTV must be used within IPTVProvider");
  return ctx;
}
