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
import { apiRequest } from "@/src/api";
import { log, safeUrl } from "@/src/utils/log";

export type Channel = {
  id: string;
  name: string;
  url: string;
  logo?: string | null;
  group?: string | null;
  tvg_id?: string | null;
  kind: "live" | "vod" | "series";
  stream_id?: number;
  series_id?: number;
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
  backend: "@jarvis/backend",
};

const DEFAULT_BACKEND = (process.env.EXPO_PUBLIC_BACKEND_URL || "").trim();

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

type ChannelsResponse = { source_id: string; count: number; channels: Channel[] };
type StalkerResponse = ChannelsResponse & {
  portal?: string;
  mac?: string;
  account?: Record<string, unknown>;
  warnings?: string[];
};

type IPTVContextType = {
  backendUrl: string;
  setBackendUrl: (url: string) => Promise<void>;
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
  const [backendUrl, setBackendUrlState] = useState<string>(DEFAULT_BACKEND);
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
    log.info("HYDRATE_START", `defaultBackend=${DEFAULT_BACKEND ? safeUrl(DEFAULT_BACKEND) : "(empty)"}`);
    (async () => {
      try {
        const [savedBackend, channelsRaw, favoritesRaw, secureSource, legacySource] =
          await Promise.all([
            AsyncStorage.getItem(STORAGE_KEYS.backend),
            AsyncStorage.getItem(STORAGE_KEYS.channels),
            AsyncStorage.getItem(STORAGE_KEYS.favorites),
            SecureStore.getItemAsync(STORAGE_KEYS.sourceSecure).catch(() => null),
            AsyncStorage.getItem(STORAGE_KEYS.sourceLegacy),
          ]);
        if (!mounted) return;
        log.info(
          "HYDRATE_READ",
          `backend=${savedBackend ? safeUrl(savedBackend) : "(unset)"}`,
          `channelsBytes=${channelsRaw ? channelsRaw.length : 0}`,
          `secureSource=${secureSource ? "yes" : "no"}`,
          `legacySource=${legacySource ? "yes" : "no"}`,
          `ms=${Date.now() - startedAt}`
        );
        if (savedBackend !== null && savedBackend.trim()) setBackendUrlState(savedBackend);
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

  const setBackendUrl = useCallback(async (url: string) => {
    const clean = (url || "").trim().replace(/\/+$/, "");
    log.info("SET_BACKEND", clean ? safeUrl(clean) : "(empty)");
    setBackendUrlState(clean);
    try {
      await AsyncStorage.setItem(STORAGE_KEYS.backend, clean);
    } catch (error) {
      log.warn("PERSIST_BACKEND_ERR", error);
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
      log.info(
        "LOAD_M3U_URL_START",
        `url=${safeUrl(url)}`,
        `mac=${mac ? `${mac.slice(0, 8)}:…:${mac.slice(-5)}` : "(none)"}`,
        `backend=${backendUrl ? safeUrl(backendUrl) : "(empty)"}`
      );
      setLoading(true);
      setLoadError(null);
      try {
        const body: { url: string; mac?: string } = { url };
        if (mac) body.mac = mac;
        const data = await apiRequest<ChannelsResponse>(backendUrl, "/api/playlist/parse", {
          method: "POST",
          body,
          timeoutMs: 90000,
        });
        const nextChannels = Array.isArray(data.channels) ? data.channels : [];
        log.info("LOAD_M3U_URL_OK", `channels=${nextChannels.length}`, `sourceId=${data.source_id}`);
        await applyLoaded(nextChannels, {
          type: "m3u_url",
          url,
          ...(mac ? { mac } : {}),
          sourceId: data.source_id,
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
    [applyLoaded, backendUrl]
  );

  const loadM3URaw = useCallback(
    async (content: string) => {
      log.info("LOAD_M3U_RAW_START", `bytes=${content.length}`, `backend=${backendUrl ? safeUrl(backendUrl) : "(empty)"}`);
      setLoading(true);
      setLoadError(null);
      try {
        const data = await apiRequest<ChannelsResponse>(backendUrl, "/api/playlist/parse-raw", {
          method: "POST",
          body: { content },
          timeoutMs: 90000,
        });
        const nextChannels = Array.isArray(data.channels) ? data.channels : [];
        log.info("LOAD_M3U_RAW_OK", `channels=${nextChannels.length}`, `sourceId=${data.source_id}`);
        await applyLoaded(nextChannels, {
          type: "m3u_file",
          url: "local-file",
          sourceId: data.source_id,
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
    [applyLoaded, backendUrl]
  );

  const loadXtream = useCallback(
    async (host: string, username: string, password: string) => {
      log.info("LOAD_XTREAM_START", `host=${safeUrl(host)}`, `user=${username}`);
      setLoading(true);
      setLoadError(null);
      try {
        const data = await apiRequest<ChannelsResponse>(backendUrl, "/api/xtream/load", {
          method: "POST",
          body: { host, username, password },
          timeoutMs: 120000,
        });
        const nextChannels = Array.isArray(data.channels) ? data.channels : [];
        log.info("LOAD_XTREAM_OK", `channels=${nextChannels.length}`, `sourceId=${data.source_id}`);
        await applyLoaded(nextChannels, {
          type: "xtream",
          host,
          username,
          password,
          sourceId: data.source_id,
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
    [applyLoaded, backendUrl]
  );

  const loadStalker = useCallback(
    async (portal: string, mac: string) => {
      log.info("LOAD_STALKER_START", `portal=${safeUrl(portal)}`, `mac=${mac.slice(0, 8)}:…:${mac.slice(-5)}`);
      setLoading(true);
      setLoadError(null);
      try {
        const data = await apiRequest<StalkerResponse>(backendUrl, "/api/stalker/load", {
          method: "POST",
          body: { portal, mac },
          // Large portals (15k+ channels) can take a few minutes on first load.
          timeoutMs: 420000,
        });
        const nextChannels = Array.isArray(data.channels) ? data.channels : [];
        log.info(
          "LOAD_STALKER_RESP",
          `channels=${nextChannels.length}`,
          `sourceId=${data.source_id}`,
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
          sourceId: data.source_id,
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
    [applyLoaded, backendUrl]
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
        const data = await apiRequest<{ url: string }>(backendUrl, "/api/stalker/link", {
          method: "POST",
          body: {
            portal: source.portal,
            mac: source.mac,
            kind: channel.kind,
            cmd: channel.cmd,
          },
          timeoutMs: 45000,
        });
        if (!data?.url) throw new Error("Portalul nu a returnat un link de redare.");
        log.info("RESOLVE_STREAM_OK", safeUrl(data.url));
        return data.url;
      }
      if (channel.kind === "series") {
        throw new Error("Seriile nu au episoade încă — alege un canal Live sau VOD.");
      }
      throw new Error("Canalul nu are un stream valid.");
    },
    [backendUrl, source]
  );

  const clearSource = useCallback(async () => {
    log.info("CLEAR_SOURCE", `previous=${source ? source.type : "none"}`);
    const previous = source;
    setSource(null);
    setChannels([]);
    setActiveChannel(null);
    await Promise.all([
      persistSource(null),
      AsyncStorage.removeItem(STORAGE_KEYS.channels).catch(() => {}),
    ]);
    if (previous && (previous.type === "m3u_url" || previous.type === "m3u_file")) {
      try {
        await apiRequest(backendUrl, `/api/playlist/${encodeURIComponent(previous.sourceId)}`, {
          method: "DELETE",
          timeoutMs: 10000,
        });
      } catch (error) {
        // Backend cache cleanup is best-effort.
        log.warn("CLEAR_SOURCE_REMOTE_ERR", error);
      }
    }
  }, [backendUrl, persistSource, source]);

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
      backendUrl,
      setBackendUrl,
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
      backendUrl,
      setBackendUrl,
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
