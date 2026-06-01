import React, { useEffect, useState } from "react";
import { View, Text, StyleSheet, Pressable, ActivityIndicator } from "react-native";
import { useRouter } from "expo-router";
import { useVideoPlayer, VideoView } from "expo-video";
import { Ionicons } from "@expo/vector-icons";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { theme } from "@/src/theme";
import { useIPTV } from "@/src/store/iptv-store";

export default function PlayerScreen() {
  const router = useRouter();
  const insets = useSafeAreaInsets();
  const { activeChannel, toggleFavorite, isFavorite } = useIPTV();
  const [engineStatus, setEngineStatus] = useState<string>("INIT");
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const player = useVideoPlayer(activeChannel?.url || "", (p) => {
    p.loop = false;
    p.muted = false;
    if (activeChannel?.url) {
      p.play();
    }
  });

  useEffect(() => {
    if (!player) return;
    const sub = player.addListener("statusChange", (event: any) => {
      const status = event?.status || "";
      setEngineStatus(String(status).toUpperCase());
      if (status === "error") {
        setErrorMsg("Stream playback failed — codec/format unsupported on this device.");
      } else if (status === "readyToPlay") {
        setErrorMsg(null);
      }
    });
    return () => sub.remove();
  }, [player]);

  if (!activeChannel) {
    return (
      <View style={s.fallback}>
        <Text style={s.fallbackText}>NO STREAM ACTIVE</Text>
        <Pressable onPress={() => router.back()} style={s.closeBtn}>
          <Text style={s.closeBtnText}>RETURN</Text>
        </Pressable>
      </View>
    );
  }

  const fav = isFavorite(activeChannel.id);

  return (
    <View style={[s.root, { paddingTop: insets.top }]}>
      {/* Top Bar */}
      <View style={s.topBar}>
        <Pressable
          testID="player-close-btn"
          onPress={() => router.back()}
          hitSlop={12}
          style={s.iconBtn}
        >
          <Ionicons name="chevron-back" size={22} color={theme.colors.accent} />
        </Pressable>
        <View style={{ flex: 1 }}>
          <Text style={s.title} numberOfLines={1}>
            {activeChannel.name}
          </Text>
          <Text style={s.subtitle} numberOfLines={1}>
            {(activeChannel.group || "UNCATEGORIZED").toUpperCase()} · {activeChannel.kind.toUpperCase()}
          </Text>
        </View>
        <Pressable
          testID="player-fav-btn"
          onPress={() => toggleFavorite(activeChannel.id)}
          hitSlop={12}
          style={s.iconBtn}
        >
          <Ionicons
            name={fav ? "star" : "star-outline"}
            size={22}
            color={fav ? theme.colors.amber : theme.colors.accent}
          />
        </Pressable>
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
        {errorMsg && (
          <View style={s.errorOverlay} pointerEvents="none">
            <Ionicons name="warning" size={28} color={theme.colors.red} />
            <Text style={s.errorTitle}>STREAM FAILED</Text>
            <Text style={s.errorBody}>{errorMsg}</Text>
          </View>
        )}
        {engineStatus === "LOADING" && !errorMsg && (
          <View style={s.loadingOverlay} pointerEvents="none">
            <ActivityIndicator color={theme.colors.accent} />
            <Text style={s.loadingText}>BUFFERING STREAM...</Text>
          </View>
        )}
      </View>

      {/* HUD */}
      <View style={s.hud}>
        <View style={s.hudRow}>
          <Text style={s.hudLabel}>ENGINE</Text>
          <Text style={s.hudVal}>{engineStatus}</Text>
        </View>
        <View style={s.hudRow}>
          <Text style={s.hudLabel}>KIND</Text>
          <Text style={s.hudVal}>{activeChannel.kind.toUpperCase()}</Text>
        </View>
        <View style={s.hudRow}>
          <Text style={s.hudLabel}>URL</Text>
          <Text style={s.hudVal} numberOfLines={1}>
            {activeChannel.url}
          </Text>
        </View>
      </View>

      <View style={s.controls}>
        <Pressable
          testID="player-play-btn"
          onPress={() => {
            if (!player) return;
            // Toggle play/pause
            if (player.playing) {
              player.pause();
            } else {
              player.play();
            }
          }}
          style={[s.ctrlBtn, s.ctrlPrimary]}
        >
          <Ionicons name="play" size={16} color={theme.colors.bg} />
          <Text style={[s.ctrlText, { color: theme.colors.bg }]}>PLAY / PAUSE</Text>
        </Pressable>
        <Pressable
          testID="player-reload-btn"
          onPress={() => {
            if (!player) return;
            player.replace(activeChannel.url);
            player.play();
          }}
          style={[s.ctrlBtn, s.ctrlGhost]}
        >
          <Ionicons name="refresh" size={16} color={theme.colors.accent} />
          <Text style={s.ctrlText}>RELOAD</Text>
        </Pressable>
      </View>
    </View>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: theme.colors.bg },
  topBar: {
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: 12,
    paddingBottom: 12,
    gap: 8,
    borderBottomColor: theme.colors.border,
    borderBottomWidth: 1,
  },
  iconBtn: { padding: 6 },
  title: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 14,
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
    aspectRatio: 16 / 9,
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
    fontSize: 13,
    letterSpacing: 2,
  },
  errorBody: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 11,
    letterSpacing: 0.5,
    textAlign: "center",
    lineHeight: 16,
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
  controls: { flexDirection: "row", gap: 8, padding: 12 },
  ctrlBtn: {
    flex: 1,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 8,
    height: 44,
    borderRadius: 4,
  },
  ctrlPrimary: { backgroundColor: theme.colors.accent },
  ctrlGhost: {
    borderColor: theme.colors.accent,
    borderWidth: 1,
    backgroundColor: "transparent",
  },
  ctrlText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 11,
    letterSpacing: 2,
  },
  fallback: { flex: 1, backgroundColor: theme.colors.bg, alignItems: "center", justifyContent: "center", gap: 16 },
  fallbackText: { fontFamily: theme.font.mono, color: theme.colors.textDim, fontSize: 13, letterSpacing: 2 },
  closeBtn: { paddingHorizontal: 20, paddingVertical: 10, borderColor: theme.colors.accent, borderWidth: 1, borderRadius: 4 },
  closeBtnText: { fontFamily: theme.font.mono, color: theme.colors.accent, fontSize: 11, letterSpacing: 2 },
});
