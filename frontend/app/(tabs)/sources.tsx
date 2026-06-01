import React, { useState } from "react";
import {
  View,
  Text,
  StyleSheet,
  Pressable,
  TextInput,
  ScrollView,
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
} from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { Ionicons } from "@expo/vector-icons";
import * as DocumentPicker from "expo-document-picker";
import { theme } from "@/src/theme";
import { useIPTV } from "@/src/store/iptv-store";

type Mode = "m3u_url" | "xtream";

export default function SourcesScreen() {
  const insets = useSafeAreaInsets();
  const { source, channels, loading, loadError, loadM3UUrl, loadXtream, loadM3URaw, clearSource } =
    useIPTV();

  const [mode, setMode] = useState<Mode>("m3u_url");
  const [m3uUrl, setM3uUrl] = useState("");
  const [host, setHost] = useState("");
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [toast, setToast] = useState<string | null>(null);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(null), 2500);
  };

  const onSubmit = async () => {
    try {
      if (mode === "m3u_url") {
        if (!m3uUrl.trim()) {
          showToast("Provide an M3U URL");
          return;
        }
        await loadM3UUrl(m3uUrl.trim());
        showToast("Playlist loaded");
      } else {
        if (!host.trim() || !username.trim() || !password.trim()) {
          showToast("Fill in all Xtream fields");
          return;
        }
        await loadXtream(host.trim(), username.trim(), password.trim());
        showToast("Xtream synced");
      }
    } catch (e: any) {
      showToast(e.message || "Load failed");
    }
  };

  const onPickFile = async () => {
    try {
      const res = await DocumentPicker.getDocumentAsync({
        type: ["audio/x-mpegurl", "application/x-mpegurl", "*/*"],
        copyToCacheDirectory: true,
      });
      if (res.canceled || !res.assets?.[0]) return;
      const asset = res.assets[0];
      const r = await fetch(asset.uri);
      const text = await r.text();
      await loadM3URaw(text);
      showToast("File parsed");
    } catch (e: any) {
      showToast(e.message || "File parse failed");
    }
  };

  const stats = [
    { label: "TOTAL", value: channels.length },
    { label: "LIVE", value: channels.filter((c) => c.kind === "live").length },
    { label: "VOD", value: channels.filter((c) => c.kind === "vod").length },
    { label: "SERIES", value: channels.filter((c) => c.kind === "series").length },
  ];

  return (
    <KeyboardAvoidingView
      behavior={Platform.OS === "ios" ? "padding" : "height"}
      style={{ flex: 1, backgroundColor: theme.colors.bg }}
    >
      <View style={[s.headerWrap, { paddingTop: insets.top + 6 }]}>
        <View style={s.headerRow}>
          <View style={s.statusDot} />
          <Text style={s.headerTitle}>JARVIS // SOURCES</Text>
          <Text style={s.headerCount}>V36.1</Text>
        </View>
        <Text style={s.headerSub}>IPTV NETWORK INGESTION</Text>
      </View>

      <ScrollView
        style={{ flex: 1 }}
        contentContainerStyle={{ paddingHorizontal: 16, paddingBottom: 80 }}
        keyboardShouldPersistTaps="handled"
      >
        {/* Active source card */}
        <View style={s.panel} testID="active-source-panel">
          <Text style={s.panelLabel}>ACTIVE CACHE</Text>
          {source ? (
            <>
              <Text style={s.panelValue} numberOfLines={1}>
                {source.type === "m3u_url"
                  ? `M3U · ${source.url === "local-file" ? "LOCAL FILE" : source.url}`
                  : `XTREAM · ${source.username}@${source.host}`}
              </Text>
              <View style={s.statsRow}>
                {stats.map((st) => (
                  <View key={st.label} style={s.statBox}>
                    <Text style={s.statVal}>{st.value}</Text>
                    <Text style={s.statLbl}>{st.label}</Text>
                  </View>
                ))}
              </View>
              <Pressable
                testID="clear-source-btn"
                onPress={clearSource}
                style={[s.btn, s.btnGhost, { marginTop: 12 }]}
              >
                <Ionicons name="trash-outline" size={14} color={theme.colors.red} />
                <Text style={[s.btnText, { color: theme.colors.red }]}>PURGE CACHE</Text>
              </Pressable>
            </>
          ) : (
            <Text style={s.panelEmpty}>NO ACTIVE SOURCE — INJECT BELOW</Text>
          )}
        </View>

        {/* Mode toggle */}
        <View style={s.modeRow}>
          <Pressable
            testID="mode-m3u"
            onPress={() => setMode("m3u_url")}
            style={[s.modeBtn, mode === "m3u_url" && s.modeBtnActive]}
          >
            <Text style={[s.modeText, mode === "m3u_url" && s.modeTextActive]}>M3U</Text>
          </Pressable>
          <Pressable
            testID="mode-xtream"
            onPress={() => setMode("xtream")}
            style={[s.modeBtn, mode === "xtream" && s.modeBtnActive]}
          >
            <Text style={[s.modeText, mode === "xtream" && s.modeTextActive]}>XTREAM</Text>
          </Pressable>
        </View>

        {/* Forms */}
        {mode === "m3u_url" ? (
          <View style={s.formCard}>
            <Text style={s.fieldLabel}>M3U PLAYLIST URL</Text>
            <TextInput
              testID="m3u-url-input"
              value={m3uUrl}
              onChangeText={setM3uUrl}
              placeholder="https://example.com/playlist.m3u"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              autoCapitalize="none"
              autoCorrect={false}
              keyboardType="url"
            />
            <Pressable
              testID="load-m3u-url-btn"
              onPress={onSubmit}
              disabled={loading}
              style={[s.btn, s.btnPrimary, loading && { opacity: 0.6 }]}
            >
              {loading ? (
                <ActivityIndicator color={theme.colors.bg} size="small" />
              ) : (
                <>
                  <Ionicons name="play" size={14} color={theme.colors.bg} />
                  <Text style={[s.btnText, { color: theme.colors.bg }]}>LOAD URL</Text>
                </>
              )}
            </Pressable>

            <View style={s.divider}>
              <View style={s.dividerLine} />
              <Text style={s.dividerText}>OR</Text>
              <View style={s.dividerLine} />
            </View>

            <Pressable
              testID="pick-file-btn"
              onPress={onPickFile}
              disabled={loading}
              style={[s.btn, s.btnGhost]}
            >
              <Ionicons name="folder-open-outline" size={14} color={theme.colors.accent} />
              <Text style={s.btnText}>SELECT LOCAL .M3U FILE</Text>
            </Pressable>
          </View>
        ) : (
          <View style={s.formCard}>
            <Text style={s.fieldLabel}>XTREAM HOST</Text>
            <TextInput
              testID="xtream-host-input"
              value={host}
              onChangeText={setHost}
              placeholder="http://server.tld:8080"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              autoCapitalize="none"
              autoCorrect={false}
              keyboardType="url"
            />
            <Text style={s.fieldLabel}>USERNAME</Text>
            <TextInput
              testID="xtream-user-input"
              value={username}
              onChangeText={setUsername}
              placeholder="user"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              autoCapitalize="none"
              autoCorrect={false}
            />
            <Text style={s.fieldLabel}>PASSWORD</Text>
            <TextInput
              testID="xtream-pass-input"
              value={password}
              onChangeText={setPassword}
              placeholder="••••••••"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              secureTextEntry
              autoCapitalize="none"
              autoCorrect={false}
            />
            <Pressable
              testID="load-xtream-btn"
              onPress={onSubmit}
              disabled={loading}
              style={[s.btn, s.btnPrimary, loading && { opacity: 0.6 }]}
            >
              {loading ? (
                <ActivityIndicator color={theme.colors.bg} size="small" />
              ) : (
                <>
                  <Ionicons name="flash" size={14} color={theme.colors.bg} />
                  <Text style={[s.btnText, { color: theme.colors.bg }]}>SYNC XTREAM</Text>
                </>
              )}
            </Pressable>
          </View>
        )}

        {loadError ? (
          <View style={s.errorBox} testID="error-msg">
            <Ionicons name="alert-circle" size={14} color={theme.colors.red} />
            <Text style={s.errorText}>{loadError}</Text>
          </View>
        ) : null}

        <Text style={s.footnote}>
          BOOTSTRAPPING MATRIX · CORE ACTIVE · V36.1{"\n"}
          STREAMS ARE PLAYED VIA expo-video (HLS .m3u8 SUPPORTED).
        </Text>
      </ScrollView>

      {toast && (
        <View style={s.toast} testID="toast">
          <Text style={s.toastText}>{toast}</Text>
        </View>
      )}
    </KeyboardAvoidingView>
  );
}

const s = StyleSheet.create({
  headerWrap: {
    paddingHorizontal: 16,
    paddingBottom: 12,
    borderBottomColor: theme.colors.border,
    borderBottomWidth: 1,
  },
  headerRow: { flexDirection: "row", alignItems: "center", gap: 8 },
  statusDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: theme.colors.accent,
  },
  headerTitle: {
    flex: 1,
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 13,
    letterSpacing: 2,
  },
  headerCount: {
    fontFamily: theme.font.mono,
    color: theme.colors.cyan,
    fontSize: 12,
    letterSpacing: 1,
  },
  headerSub: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 10,
    letterSpacing: 1,
    marginTop: 4,
  },
  panel: {
    marginTop: 16,
    padding: 14,
    backgroundColor: theme.colors.bgPanel,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 6,
  },
  panelLabel: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 10,
    letterSpacing: 2,
  },
  panelValue: {
    fontFamily: theme.font.mono,
    color: theme.colors.text,
    fontSize: 12,
    letterSpacing: 0.5,
    marginTop: 6,
  },
  panelEmpty: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 11,
    letterSpacing: 1,
    marginTop: 8,
  },
  statsRow: { flexDirection: "row", marginTop: 12, gap: 8 },
  statBox: {
    flex: 1,
    padding: 8,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 4,
    backgroundColor: theme.colors.bg,
  },
  statVal: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 16,
    letterSpacing: 1,
  },
  statLbl: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 9,
    letterSpacing: 1.5,
    marginTop: 2,
  },
  modeRow: { flexDirection: "row", marginTop: 16, gap: 8 },
  modeBtn: {
    flex: 1,
    height: 40,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 6,
    alignItems: "center",
    justifyContent: "center",
    backgroundColor: theme.colors.bgPanel,
  },
  modeBtnActive: {
    borderColor: theme.colors.accent,
    backgroundColor: "rgba(22,255,178,0.08)",
  },
  modeText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 12,
    letterSpacing: 2,
  },
  modeTextActive: { color: theme.colors.accent },
  formCard: {
    marginTop: 12,
    padding: 14,
    backgroundColor: theme.colors.bgPanel,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 6,
  },
  fieldLabel: {
    fontFamily: theme.font.mono,
    color: theme.colors.accentDim,
    fontSize: 10,
    letterSpacing: 1.5,
    marginBottom: 6,
    marginTop: 6,
  },
  input: {
    height: 42,
    paddingHorizontal: 12,
    backgroundColor: theme.colors.bg,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 4,
    color: theme.colors.text,
    fontFamily: theme.font.mono,
    fontSize: 12,
    letterSpacing: 0.5,
  },
  btn: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 8,
    height: 44,
    borderRadius: 4,
    marginTop: 12,
  },
  btnPrimary: {
    backgroundColor: theme.colors.accent,
  },
  btnGhost: {
    borderColor: theme.colors.accent,
    borderWidth: 1,
    backgroundColor: "transparent",
  },
  btnText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 12,
    letterSpacing: 2,
  },
  divider: { flexDirection: "row", alignItems: "center", marginVertical: 12, gap: 8 },
  dividerLine: { flex: 1, height: 1, backgroundColor: theme.colors.border },
  dividerText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 10,
    letterSpacing: 2,
  },
  errorBox: {
    marginTop: 12,
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
    padding: 10,
    borderColor: theme.colors.red,
    borderWidth: 1,
    borderRadius: 4,
    backgroundColor: "rgba(255,77,109,0.08)",
  },
  errorText: {
    flex: 1,
    fontFamily: theme.font.mono,
    color: theme.colors.red,
    fontSize: 11,
    letterSpacing: 0.5,
  },
  footnote: {
    fontFamily: theme.font.mono,
    color: theme.colors.textMuted,
    fontSize: 9,
    letterSpacing: 1.2,
    marginTop: 20,
    lineHeight: 16,
  },
  toast: {
    position: "absolute",
    bottom: 20,
    left: 20,
    right: 20,
    padding: 12,
    backgroundColor: theme.colors.bgElevated,
    borderColor: theme.colors.accent,
    borderWidth: 1,
    borderRadius: 6,
  },
  toastText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 11,
    letterSpacing: 1,
    textAlign: "center",
  },
});
