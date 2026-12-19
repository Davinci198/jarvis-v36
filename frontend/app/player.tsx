import React, { useCallback, useEffect, useState } from "react";
import {
  View,
  Text,
  StyleSheet,
  ActivityIndicator,
  TVFocusGuideView,
  useTVEventHandler,
} from "react-native";
import { useRouter } from "expo-router";
import { useVideoPlayer, VideoView } from "expo-video";
import { Ionicons } from "@expo/vector-icons";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { theme } from "@/src/theme";
import { useIPTV, Channel } from "@/src/store/iptv-store";
import { FPressable } from "@/src/components/FPressable";
import { openInVlc, openWithChooser } from "@/src/utils/externalPlayer";
import { log, safeUrl } from "@/src/utils/log";

function maskStreamUrl(url: string): string {
  try {
    const parsed = new URL(url);
    const parts = parsed.pathname.split("/").filter(Boolean);
    // Xtream URLs look like /live/<user>/<pass>/<id>.m3u8 — hide credentials.
    if (parts.length >= 4 && ["live", "movie", "series"].includes(parts[0])) {
      parts[1] = "••••";
      parts[2] = "••••";
    }
    const auth = parsed.username || parsed.password ? "••••@" : "";
    const query = parsed.search ? "?…" : "";
    return `${parsed.protocol}//${auth}${parsed.host}/${parts.join("/")}${query}`;
  } catch {
    return url.replace(/\/\/([^@/]+)@/, "//••••@").replace(/\?.*$/, "?…");
  }
}

type PlayerViewProps = {
  channel: Channel;
  streamUrl: string;
  topInset: number;
  onBack: () => void;
};

function PlayerView({ channel, streamUrl, topInset, onBack }: PlayerViewProps) {
  const { toggleFavorite, isFavorite } = useIPTV();
  const [engineStatus, setEngineStatus] = useState<string>("INIT");
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [externalNotice, setExternalNotice] = useState<string | null>(null);

  const player = useVideoPlayer(streamUrl, (p) => {
    p.loop = false;
    p.muted = false;
    p.play();
  });

  useEffect(() => {
    log.info(
      "PLAYER_VIEW_MOUNT",
      `name=${channel.name}`,
      `kind=${channel.kind}`,
      `url=${safeUrl(streamUrl)}`
    );
    return () => {
      log.info("PLAYER_VIEW_UNMOUNT", `name=${channel.name}`);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!player) return;
    const sub = player.addListener("statusChange", (event: any) => {
      const status = event?.status || "";
      log.info("PLAYER_STATUS", `status=${String(status)}`);
      if (status === "error") {
        log.error("PLAYER_STATUS_ERROR", `event=${JSON.stringify(event)}`);
      }
      setEngineStatus(String(status).toUpperCase());
      if (status === "error") {
        setErrorMsg("Stream playback failed — codec/format unsupported on this device.");
      } else if (status === "readyToPlay") {
        setErrorMsg(null);
      }
    });
    return () => sub.remove();
  }, [player]);

  const togglePlay = useCallback(() => {
    if (!player) return;
    if (player.playing) player.pause();
    else player.play();
  }, [player]);

  useTVEventHandler((event: any) => {
    if (event?.eventType === "playPause") togglePlay();
  });

  const launchExternal = useCallback(
    async (target: "vlc" | "chooser") => {
      log.info("EXTERNAL_PLAYER_PRESS", `target=${target}`, `url=${safeUrl(streamUrl)}`);
      setExternalNotice(null);
      try {
        const result = target === "vlc" ? await openInVlc(streamUrl) : await openWithChooser(streamUrl);
        log.info("EXTERNAL_PLAYER_RESULT", `target=${target}`, `launched=${String(result.launched)}`, result.error || "");
        if (!result.launched) {
          setExternalNotice(result.error || "Nu am găsit un player extern instalat.");
        }
      } catch (error: any) {
        log.error("EXTERNAL_PLAYER_ERR", `target=${target}`, error);
        setExternalNotice(error?.message || "Player extern indisponibil.");
      }
    },
    [streamUrl]
  );

  const fav = isFavorite(channel.id);

  return (
    <View style={[s.root, { paddingTop: topInset }]}>
      {/* Top Bar */}
      <View style={s.topBar}>
        <FPressable
          testID="player-close-btn"
          onPress={onBack}
          hitSlop={12}
          style={s.iconBtn}
          focusScale={1.1}
        >
          <Ionicons name="chevron-back" size={24} color={theme.colors.accent} />
        </FPressable>
        <View style={{ flex: 1 }}>
          <Text style={s.title} numberOfLines={1}>
            {channel.name}
          </Text>
          <Text style={s.subtitle} numberOfLines={1}>
            {(channel.group || "UNCATEGORIZED").toUpperCase()} · {channel.kind.toUpperCase()}
          </Text>
        </View>
        <FPressable
          testID="player-fav-btn"
          onPress={() => toggleFavorite(channel.id)}
          hitSlop={12}
          style={s.iconBtn}
          focusScale={1.1}
        >
          <Ionicons
            name={fav ? "star" : "star-outline"}
            size={22}
            color={fav ? theme.colors.amber : theme.colors.accent}
          />
        </FPressable>
      </View>

      {/* Video */}
      <View style={s.videoBox}>
        <VideoView
          style={s.video}
          player={player}
          allowsFullscreen
          allowsPictureInPicture
          contentFit="contain"
          nativeControls
        />
        {errorMsg ? (
          <View style={s.errorOverlay} pointerEvents="none">
            <Ionicons name="warning" size={28} color={theme.colors.red} />
            <Text style={s.errorTitle}>STREAM FAILED</Text>
            <Text style={s.errorBody}>{errorMsg}</Text>
            <Text style={s.errorBody}>Încearcă „VLC” — unele stream-uri merg doar în player extern.</Text>
          </View>
        ) : null}
        {engineStatus === "LOADING" && !errorMsg ? (
          <View style={s.loadingOverlay} pointerEvents="none">
            <ActivityIndicator color={theme.colors.accent} />
            <Text style={s.loadingText}>BUFFERING STREAM...</Text>
          </View>
        ) : null}
      </View>

      {/* HUD */}
      <View style={s.hud}>
        <View style={s.hudRow}>
          <Text style={s.hudLabel}>ENGINE</Text>
          <Text style={s.hudVal}>{engineStatus}</Text>
        </View>
        <View style={s.hudRow}>
          <Text style={s.hudLabel}>KIND</Text>
          <Text style={s.hudVal}>{channel.kind.toUpperCase()}</Text>
        </View>
        <View style={s.hudRow}>
          <Text style={s.hudLabel}>URL</Text>
          <Text style={s.hudVal} numberOfLines={1}>
            {maskStreamUrl(streamUrl)}
          </Text>
        </View>
      </View>

      {externalNotice ? (
        <View style={s.externalNotice}>
          <Ionicons name="alert-circle" size={14} color={theme.colors.amber} />
          <Text style={s.externalNoticeText}>{externalNotice}</Text>
        </View>
      ) : null}

      <TVFocusGuideView autoFocus style={s.controls}>
        <FPressable
          testID="player-play-btn"
          onPress={togglePlay}
          style={[s.ctrlBtn, s.ctrlPrimary]}
          focusScale={1.05}
        >
          <Ionicons name="play" size={18} color={theme.colors.bg} />
          <Text style={[s.ctrlText, { color: theme.colors.bg }]}>PLAY / PAUSE</Text>
        </FPressable>
        <FPressable
          testID="player-reload-btn"
          onPress={() => {
            if (!player) return;
            player.replace(streamUrl);
            player.play();
          }}
          style={[s.ctrlBtn, s.ctrlGhost]}
          focusScale={1.05}
        >
          <Ionicons name="refresh" size={18} color={theme.colors.accent} />
          <Text style={s.ctrlText}>RELOAD</Text>
        </FPressable>
        <FPressable
          testID="player-vlc-btn"
          onPress={() => launchExternal("vlc")}
          style={[s.ctrlBtn, s.ctrlGhost]}
          focusScale={1.05}
        >
          <Ionicons name="open-outline" size={18} color={theme.colors.accent} />
          <Text style={s.ctrlText}>VLC</Text>
        </FPressable>
        <FPressable
          testID="player-chooser-btn"
          onPress={() => launchExternal("chooser")}
          style={[s.ctrlBtn, s.ctrlGhost]}
          focusScale={1.05}
        >
          <Ionicons name="apps-outline" size={18} color={theme.colors.accent} />
          <Text style={s.ctrlText}>ALTE PLAYERE</Text>
        </FPressable>
      </TVFocusGuideView>
    </View>
  );
}

export default function PlayerScreen() {
  const router = useRouter();
  const insets = useSafeAreaInsets();
  const { activeChannel, resolveStreamUrl } = useIPTV();
  const [streamUrl, setStreamUrl] = useState<string | null>(null);
  const [resolveError, setResolveError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    log.info(
      "PLAYER_SCREEN",
      "effect",
      `channel=${activeChannel ? activeChannel.name : "none"}`,
      `attempt=${attempt}`
    );
    if (!activeChannel) {
      setStreamUrl(null);
      return;
    }
    setStreamUrl(null);
    setResolveError(null);
    (async () => {
      try {
        const url = await resolveStreamUrl(activeChannel);
        log.info("PLAYER_STREAM_RESOLVED", `name=${activeChannel.name}`, safeUrl(url));
        if (!cancelled) setStreamUrl(url);
      } catch (error: any) {
        log.error("PLAYER_STREAM_RESOLVE_ERR", `name=${activeChannel.name}`, error);
        if (!cancelled) setResolveError(error?.message || "Stream indisponibil");
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [activeChannel, resolveStreamUrl, attempt]);

  if (!activeChannel) {
    return (
      <View style={s.fallback}>
        <Text style={s.fallbackText}>NO STREAM ACTIVE</Text>
        <FPressable onPress={() => router.back()} style={s.closeBtn}>
          <Text style={s.closeBtnText}>RETURN</Text>
        </FPressable>
      </View>
    );
  }

  if (resolveError) {
    return (
      <View style={[s.fallback, { paddingTop: insets.top }]}>
        <Ionicons name="warning" size={36} color={theme.colors.red} />
        <Text style={s.fallbackText}>STREAM INDISPONIBIL</Text>
        <Text style={s.fallbackDetail}>{resolveError}</Text>
        <View style={s.fallbackRow}>
          <FPressable onPress={() => setAttempt((value) => value + 1)} style={s.closeBtn}>
            <Text style={s.closeBtnText}>REÎNCEARCĂ</Text>
          </FPressable>
          <FPressable onPress={() => router.back()} style={s.closeBtn}>
            <Text style={s.closeBtnText}>ÎNAPOI</Text>
          </FPressable>
        </View>
      </View>
    );
  }

  if (!streamUrl) {
    return (
      <View style={[s.fallback, { paddingTop: insets.top }]}>
        <ActivityIndicator color={theme.colors.accent} />
        <Text style={s.fallbackText}>RESOLVING STREAM...</Text>
        <FPressable onPress={() => router.back()} style={s.closeBtn}>
          <Text style={s.closeBtnText}>ÎNAPOI</Text>
        </FPressable>
      </View>
    );
  }

  return (
    <PlayerView
      key={`${streamUrl}-${attempt}`}
      channel={activeChannel}
      streamUrl={streamUrl}
      topInset={insets.top}
      onBack={() => router.back()}
    />
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: theme.colors.bg },
  topBar: {
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: 12,
    paddingBottom: 10,
    gap: 8,
    borderBottomColor: theme.colors.border,
    borderBottomWidth: 1,
  },
  iconBtn: {
    padding: 6,
    borderWidth: 2,
    borderColor: "transparent",
    borderRadius: 6,
  },
  title: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 15,
    letterSpacing: 1,
  },
  subtitle: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 10,
    letterSpacing: 1.5,
    marginTop: 2,
  },
  videoBox: {
    width: "100%",
    flex: 1,
    minHeight: 180,
    backgroundColor: "#000",
    position: "relative",
  },
  video: { width: "100%", height: "100%" },
  errorOverlay: {
    position: "absolute",
    top: 0,
    left: 0,
    right: 0,
    bottom: 0,
    alignItems: "center",
    justifyContent: "center",
    padding: 24,
    backgroundColor: "rgba(2,6,8,0.85)",
    gap: 8,
  },
  errorTitle: {
    fontFamily: theme.font.mono,
    color: theme.colors.red,
    fontSize: 14,
    letterSpacing: 2,
  },
  errorBody: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 11,
    letterSpacing: 0.5,
    textAlign: "center",
    lineHeight: 17,
  },
  loadingOverlay: {
    position: "absolute",
    bottom: 16,
    left: 16,
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    paddingHorizontal: 10,
    paddingVertical: 6,
    backgroundColor: "rgba(2,6,8,0.7)",
    borderColor: theme.colors.accent,
    borderWidth: 1,
    borderRadius: 4,
  },
  loadingText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 10,
    letterSpacing: 1.5,
  },
  hud: {
    padding: 12,
    gap: 6,
    borderBottomColor: theme.colors.border,
    borderBottomWidth: 1,
  },
  hudRow: { flexDirection: "row", alignItems: "center", gap: 12 },
  hudLabel: {
    width: 70,
    fontFamily: theme.font.mono,
    color: theme.colors.accentDim,
    fontSize: 10,
    letterSpacing: 1.5,
  },
  hudVal: {
    flex: 1,
    fontFamily: theme.font.mono,
    color: theme.colors.text,
    fontSize: 11,
    letterSpacing: 0.5,
  },
  externalNotice: {
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    marginHorizontal: 12,
    marginTop: 8,
    paddingHorizontal: 10,
    paddingVertical: 6,
    borderWidth: 1,
    borderColor: theme.colors.amber,
    borderRadius: 4,
  },
  externalNoticeText: {
    flex: 1,
    fontFamily: theme.font.mono,
    color: theme.colors.amber,
    fontSize: 10,
  },
  controls: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 8,
    padding: 12,
  },
  ctrlBtn: {
    flexGrow: 1,
    minWidth: 140,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 8,
    height: 50,
    borderRadius: 4,
    borderWidth: 2,
    borderColor: "transparent",
  },
  ctrlPrimary: { backgroundColor: theme.colors.accent },
  ctrlGhost: {
    borderColor: theme.colors.accent,
    backgroundColor: "transparent",
  },
  ctrlText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 12,
    letterSpacing: 1.5,
  },
  fallback: {
    flex: 1,
    backgroundColor: theme.colors.bg,
    alignItems: "center",
    justifyContent: "center",
    gap: 16,
    padding: 24,
  },
  fallbackText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 14,
    letterSpacing: 2,
    textAlign: "center",
  },
  fallbackDetail: {
    fontFamily: theme.font.mono,
    color: theme.colors.amber,
    fontSize: 12,
    textAlign: "center",
    lineHeight: 18,
  },
  fallbackRow: { flexDirection: "row", gap: 12 },
  closeBtn: {
    paddingHorizontal: 20,
    paddingVertical: 12,
    borderColor: theme.colors.accent,
    borderWidth: 2,
    borderRadius: 4,
  },
  closeBtnText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 12,
    letterSpacing: 2,
  },
});
