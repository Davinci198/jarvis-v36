import React, { createContext, useContext, useEffect, useState, useCallback, useMemo } from "react";
import AsyncStorage from "@react-native-async-storage/async-storage";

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
};

export type SourceConfig =
  | { type: "m3u_url"; url: string; sourceId: string }
  | {
      type: "xtream";
      host: string;
      username: string;
      password: string;
      sourceId: string;
    };

const STORAGE_KEYS = {
  source: "@jarvis/source",
  channels: "@jarvis/channels",
  favorites: "@jarvis/favorites",
};

const BACKEND = process.env.EXPO_PUBLIC_BACKEND_URL;

type IPTVContextType = {
  source: SourceConfig | null;
  channels: Channel[];
  favorites: string[];
  loading: boolean;
  loadError: string | null;
  loadM3UUrl: (url: string) => Promise<void>;
  loadXtream: (host: string, username: string, password: string) => Promise<void>;
  loadM3URaw: (content: string) => Promise<void>;
  clearSource: () => Promise<void>;
  toggleFavorite: (channelId: string) => void;
  isFavorite: (channelId: string) => boolean;
  setActiveChannel: (c: Channel | null) => void;
  activeChannel: Channel | null;
};

const IPTVContext = createContext<IPTVContextType | null>(null);

export function IPTVProvider({ children }: { children: React.ReactNode }) {
  const [source, setSource] = useState<SourceConfig | null>(null);
  const [channels, setChannels] = useState<Channel[]>([]);
  const [favorites, setFavorites] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeChannel, setActiveChannel] = useState<Channel | null>(null);

  // Hydrate
  useEffect(() => {
    (async () => {
      try {
        const [s, c, f] = await Promise.all([
          AsyncStorage.getItem(STORAGE_KEYS.source),
          AsyncStorage.getItem(STORAGE_KEYS.channels),
          AsyncStorage.getItem(STORAGE_KEYS.favorites),
        ]);
        if (s) setSource(JSON.parse(s));
        if (c) setChannels(JSON.parse(c));
        if (f) setFavorites(JSON.parse(f));
      } catch (e) {
        console.warn("hydrate error", e);
      }
    })();
  }, []);

  const persistSource = async (s: SourceConfig | null) => {
    if (s) await AsyncStorage.setItem(STORAGE_KEYS.source, JSON.stringify(s));
    else await AsyncStorage.removeItem(STORAGE_KEYS.source);
  };
  const persistChannels = async (c: Channel[]) => {
    await AsyncStorage.setItem(STORAGE_KEYS.channels, JSON.stringify(c));
  };

  const loadM3UUrl = useCallback(async (url: string) => {
    setLoading(true);
    setLoadError(null);
    try {
      const res = await fetch(`${BACKEND}/api/playlist/parse`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ url }),
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.detail || `HTTP ${res.status}`);
      }
      const data = await res.json();
      const newChans: Channel[] = data.channels || [];
      const newSource: SourceConfig = { type: "m3u_url", url, sourceId: data.source_id };
      setChannels(newChans);
      setSource(newSource);
      await Promise.all([persistChannels(newChans), persistSource(newSource)]);
    } catch (e: any) {
      setLoadError(e.message || "Failed to load playlist");
      throw e;
    } finally {
      setLoading(false);
    }
  }, []);

  const loadM3URaw = useCallback(async (content: string) => {
    setLoading(true);
    setLoadError(null);
    try {
      const res = await fetch(`${BACKEND}/api/playlist/parse-raw`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ content }),
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.detail || `HTTP ${res.status}`);
      }
      const data = await res.json();
      const newChans: Channel[] = data.channels || [];
      const newSource: SourceConfig = { type: "m3u_url", url: "local-file", sourceId: data.source_id };
      setChannels(newChans);
      setSource(newSource);
      await Promise.all([persistChannels(newChans), persistSource(newSource)]);
    } catch (e: any) {
      setLoadError(e.message || "Failed to parse file");
      throw e;
    } finally {
      setLoading(false);
    }
  }, []);

  const loadXtream = useCallback(
    async (host: string, username: string, password: string) => {
      setLoading(true);
      setLoadError(null);
      try {
        const res = await fetch(`${BACKEND}/api/xtream/load`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ host, username, password }),
        });
        if (!res.ok) {
          const err = await res.json().catch(() => ({}));
          throw new Error(err.detail || `HTTP ${res.status}`);
        }
        const data = await res.json();
        const newChans: Channel[] = data.channels || [];
        const newSource: SourceConfig = {
          type: "xtream",
          host,
          username,
          password,
          sourceId: data.source_id,
        };
        setChannels(newChans);
        setSource(newSource);
        await Promise.all([persistChannels(newChans), persistSource(newSource)]);
      } catch (e: any) {
        setLoadError(e.message || "Failed to load Xtream");
        throw e;
      } finally {
        setLoading(false);
      }
    },
    []
  );

  const clearSource = useCallback(async () => {
    setSource(null);
    setChannels([]);
    await Promise.all([
      AsyncStorage.removeItem(STORAGE_KEYS.source),
      AsyncStorage.removeItem(STORAGE_KEYS.channels),
    ]);
  }, []);

  const toggleFavorite = useCallback((id: string) => {
    setFavorites((prev) => {
      const next = prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id];
      AsyncStorage.setItem(STORAGE_KEYS.favorites, JSON.stringify(next));
      return next;
    });
  }, []);

  const isFavorite = useCallback(
    (id: string) => favorites.includes(id),
    [favorites]
  );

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
