import React, { useEffect, useState } from "react";
import {
  View,
  Text,
  StyleSheet,
  TextInput,
  ScrollView,
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
} from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { Ionicons } from "@expo/vector-icons";
import * as DocumentPicker from "expo-document-picker";
import { File as ExpoFile } from "expo-file-system";
import { theme } from "@/src/theme";
import { useIPTV } from "@/src/store/iptv-store";
import { FPressable } from "@/src/components/FPressable";
import { log, safeUrl } from "@/src/utils/log";

type Mode = "m3u_url" | "xtream" | "stalker";
const MAC_RE = /^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$/;

export default function SourcesScreen() {
  const insets = useSafeAreaInsets();
  const {
    backendUrl,
    setBackendUrl,
    source,
    channels,
    loading,
    loadError,
    loadM3UUrl,
    loadXtream,
    loadStalker,
    loadM3URaw,
    clearSource,
  } = useIPTV();

  const [mode, setMode] = useState<Mode>("m3u_url");
  const [serverUrl, setServerUrl] = useState(backendUrl);
  const [m3uUrl, setM3uUrl] = useState("");
  const [m3uMac, setM3uMac] = useState("");
  const [host, setHost] = useState("");
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [portal, setPortal] = useState("");
  const [mac, setMac] = useState("");
  const [toast, setToast] = useState<string | null>(null);

  useEffect(() => {
    setServerUrl(backendUrl);
  }, [backendUrl]);

  useEffect(() => {
    log.info(
      "SOURCES_SCREEN",
      "mounted",
      `backend=${backendUrl ? safeUrl(backendUrl) : "(empty)"}`,
      `channels=${channels.length}`,
      `source=${source ? source.type : "none"}`
    );
    return () => {
      log.info("SOURCES_SCREEN", "unmounted");
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (loadError) log.error("SOURCES_SCREEN", "loadError changed", loadError);
  }, [loadError]);

  const showToast = (msg: string) => {
    log.info("TOAST", msg);
    setToast(msg);
    setTimeout(() => setToast(null), 2500);
  };

  const onSaveServer = async () => {
    const trimmed = serverUrl.trim();
    log.info("SOURCES_ACTION", "save server pressed", `raw=${trimmed ? safeUrl(trimmed) : "(empty)"}`);
    if (!trimmed) {
      showToast("Completează URL-ul serverului");
      return;
    }
    // Users often paste the playlist link into SERVER URL. Move it where it belongs.
    const looksLikePlaylistUrl = /get\.php|player_api\.php|\.m3u(\?|$)|[?&](?:type=m3u|output=m3u)/i.test(
      trimmed
    );
    if (looksLikePlaylistUrl) {
      log.info("SOURCES_ACTION", "playlist URL pasted in server field - moved to M3U URL field");
      setM3uUrl(trimmed);
      setServerUrl("");
      setMode("m3u_url");
      showToast("E link de playlist, nu server — l-am mutat în M3U PLAYLIST URL. Apasă LOAD URL.");
      return;
    }
    try {
      await setBackendUrl(trimmed);
      showToast("Server URL salvat");
    } catch (e: any) {
      log.error("SOURCES_ACTION", "save server failed", e);
      showToast(e?.message || "Save failed");
    }
  };

  const onSubmit = async () => {
    log.info(
      "SOURCES_ACTION",
      "submit pressed",
      `mode=${mode}`,
      `loading=${String(loading)}`,
      `backend=${backendUrl ? safeUrl(backendUrl) : "(empty)"}`
    );
    try {
      if (mode === "m3u_url") {
        if (!m3uUrl.trim()) {
          showToast("Provide an M3U URL");
          return;
        }
        const optionalMac = m3uMac.trim().toUpperCase();
        if (optionalMac && !MAC_RE.test(optionalMac)) {
          showToast("MAC invalid (format AA:BB:CC:DD:EE:FF)");
          return;
        }
        log.info(
          "SOURCES_ACTION",
          "loading m3u url",
          safeUrl(m3uUrl.trim()),
          `mac=${optionalMac ? "set" : "none"}`
        );
        await loadM3UUrl(m3uUrl.trim(), optionalMac || undefined);
        showToast("Playlist loaded");
      } else if (mode === "xtream") {
        if (!host.trim() || !username.trim() || !password.trim()) {
          showToast("Fill in all Xtream fields");
          return;
        }
        log.info("SOURCES_ACTION", "loading xtream", `host=${safeUrl(host.trim())}`, `user=${username.trim()}`);
        await loadXtream(host.trim(), username.trim(), password.trim());
        showToast("Xtream synced");
      } else {
        if (!portal.trim() || !mac.trim()) {
          showToast("Completează portalul și adresa MAC");
          return;
        }
        if (!MAC_RE.test(mac.trim())) {
          showToast("MAC invalid (format AA:BB:CC:DD:EE:FF)");
          return;
        }
        log.info("SOURCES_ACTION", "loading stalker", `portal=${safeUrl(portal.trim())}`);
        await loadStalker(portal.trim(), mac.trim());
        showToast("Stalker portal synced");
      }
    } catch (e: any) {
      log.error("SOURCES_ACTION", "submit failed", e);
      showToast(e?.message || "Load failed");
    }
  };

  const onPickFile = async () => {
    log.info("SOURCES_ACTION", "pick file pressed");
    try {
      const res = await DocumentPicker.getDocumentAsync({
        type: ["audio/x-mpegurl", "application/x-mpegurl", "*/*"],
        copyToCacheDirectory: true,
      });
      log.info(
        "SOURCES_ACTION",
        "document picker result",
        `canceled=${String(Boolean(res.canceled))}`,
        `assets=${res.assets?.length ?? 0}`
      );
      if (res.canceled || !res.assets?.[0]) return;
      const asset = res.assets[0];
      log.info("SOURCES_ACTION", "picked asset", `name=${asset.name}`, `size=${asset.size ?? "?"}`, `uri=${safeUrl(asset.uri)}`);
      let text: string;
      try {
        // file:// URIs must be read with expo-file-system, not fetch().
        text = await new ExpoFile(asset.uri).text();
      } catch (fileError) {
        log.warn("SOURCES_ACTION", "ExpoFile read failed, falling back to fetch", fileError);
        const r = await fetch(asset.uri);
        text = await r.text();
      }
      log.info("SOURCES_ACTION", "file read ok", `chars=${text.length}`);
      await loadM3URaw(text);
      showToast("File parsed");
    } catch (e: any) {
      log.error("SOURCES_ACTION", "pick file failed", e);
      showToast(e?.message || "File parse failed");
    }
  };

  const stats = [
    { label: "TOTAL", value: channels.length },
    { label: "LIVE", value: channels.filter((c) => c.kind === "live").length },
    { label: "VOD", value: channels.filter((c) => c.kind === "vod").length },
    { label: "SERIES", value: channels.filter((c) => c.kind === "series").length },
  ];

  const sourceLabel = (() => {
    if (!source) return null;
    if (source.type === "m3u_url") return `M3U${source.mac ? " + MAC" : ""} · ${safeUrl(source.url)}`;
    if (source.type === "m3u_file") return "M3U · LOCAL FILE";
    if (source.type === "xtream") return `XTREAM · ${source.username}@${source.host}`;
    return `STALKER · ${source.mac} @ ${source.portal}`;
  })();

  return (
    <KeyboardAvoidingView
      behavior={Platform.OS === "ios" ? "padding" : "height"}
      style={{ flex: 1, backgroundColor: theme.colors.bg }}
    >
      <View style={[s.headerWrap, { paddingTop: insets.top + 6 }]}>
        <View style={s.headerRow}>
          <View style={s.statusDot} />
          <Text style={s.headerTitle}>JARVIS // SOURCES</Text>
          <Text style={s.headerCount}>V36.2</Text>
        </View>
        <Text style={s.headerSub}>IPTV NETWORK INGESTION · M3U / XTREAM / STALKER MAC</Text>
      </View>

      <ScrollView
        style={{ flex: 1 }}
        contentContainerStyle={{ paddingHorizontal: 16, paddingBottom: 90 }}
        keyboardShouldPersistTaps="handled"
      >
        {/* Backend server */}
        <View style={s.panel}>
          <Text style={s.panelLabel}>SERVER URL (OPȚIONAL PENTRU M3U)</Text>
          <TextInput
            testID="backend-url-input"
            value={serverUrl}
            onChangeText={setServerUrl}
            placeholder="http://192.168.1.10:8000"
            placeholderTextColor={theme.colors.textMuted}
            style={s.input}
            autoCapitalize="none"
            autoCorrect={false}
            keyboardType="url"
          />
          <FPressable
            testID="save-backend-btn"
            onPress={onSaveServer}
            style={[s.btn, s.btnGhost, { marginTop: 10 }]}
          >
            <Ionicons name="save-outline" size={14} color={theme.colors.accent} />
            <Text style={s.btnText}>SAVE SERVER URL</Text>
          </FPressable>
          <Text style={s.formHint}>
            Lasă gol pentru M3U din URL sau fișier local (se încarcă direct în aplicație).
            Completează-l doar pentru XTREAM / STALKER MAC.
          </Text>
        </View>

        {/* Active source card */}
        <View style={s.panel} testID="active-source-panel">
          <Text style={s.panelLabel}>ACTIVE CACHE</Text>
          {source && sourceLabel ? (
            <>
              <Text style={s.panelValue} numberOfLines={1}>
                {sourceLabel}
              </Text>
              <View style={s.statsRow}>
                {stats.map((st) => (
                  <View key={st.label} style={s.statBox}>
                    <Text style={s.statVal}>{st.value}</Text>
                    <Text style={s.statLbl}>{st.label}</Text>
                  </View>
                ))}
              </View>
              <FPressable
                testID="clear-source-btn"
                onPress={clearSource}
                style={[s.btn, s.btnGhost, { marginTop: 12 }]}
              >
                <Ionicons name="trash-outline" size={14} color={theme.colors.red} />
                <Text style={[s.btnText, { color: theme.colors.red }]}>PURGE CACHE</Text>
              </FPressable>
            </>
          ) : (
            <Text style={s.panelEmpty}>NO ACTIVE SOURCE — INJECT BELOW</Text>
          )}
        </View>

        {/* Mode toggle */}
        <View style={s.modeRow}>
          {(
            [
              ["m3u_url", "M3U"],
              ["xtream", "XTREAM"],
              ["stalker", "STALKER MAC"],
            ] as [Mode, string][]
          ).map(([value, label]) => (
            <FPressable
              key={value}
              testID={`mode-${value}`}
              onPress={() => {
                log.info("SOURCES_ACTION", "mode selected", value);
                setMode(value);
              }}
              style={[s.modeBtn, mode === value && s.modeBtnActive]}
            >
              <Text style={[s.modeText, mode === value && s.modeTextActive]}>{label}</Text>
            </FPressable>
          ))}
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
            <Text style={s.fieldLabel}>MAC ADDRESS (OPȚIONAL PENTRU M3U CU MAC)</Text>
            <TextInput
              testID="m3u-mac-input"
              value={m3uMac}
              onChangeText={setM3uMac}
              placeholder="00:1A:79:12:34:56"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              autoCapitalize="characters"
              autoCorrect={false}
              maxLength={17}
            />
            <Text style={s.formHint}>
              M3U din URL se încarcă direct în aplicație (fără server). Completează MAC-ul doar dacă
              linkul e „M3U cu MAC” (portal/MAG); altfel lasă gol.
            </Text>
            <FPressable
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
            </FPressable>

            <View style={s.divider}>
              <View style={s.dividerLine} />
              <Text style={s.dividerText}>OR</Text>
              <View style={s.dividerLine} />
            </View>

            <FPressable
              testID="pick-file-btn"
              onPress={onPickFile}
              disabled={loading}
              style={[s.btn, s.btnGhost]}
            >
              <Ionicons name="folder-open-outline" size={14} color={theme.colors.accent} />
              <Text style={s.btnText}>SELECT LOCAL .M3U FILE</Text>
            </FPressable>
          </View>
        ) : mode === "xtream" ? (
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
            <FPressable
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
            </FPressable>
          </View>
        ) : (
          <View style={s.formCard}>
            <Text style={s.fieldLabel}>STALKER PORTAL URL</Text>
            <TextInput
              testID="stalker-portal-input"
              value={portal}
              onChangeText={setPortal}
              placeholder="http://portal.exemplu.ro:8080/c/"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              autoCapitalize="none"
              autoCorrect={false}
              keyboardType="url"
            />
            <Text style={s.fieldLabel}>MAC ADDRESS</Text>
            <TextInput
              testID="stalker-mac-input"
              value={mac}
              onChangeText={setMac}
              placeholder="00:1A:79:12:34:56"
              placeholderTextColor={theme.colors.textMuted}
              style={s.input}
              autoCapitalize="characters"
              autoCorrect={false}
              maxLength={17}
            />
            <Text style={s.formHint}>
              Portalul MAG/Stalker se autentifică cu adresa MAC (portal.php / server/load.php).
              Adresa MAC se trimite doar către portalul ales de tine.
            </Text>
            <FPressable
              testID="load-stalker-btn"
              onPress={onSubmit}
              disabled={loading}
              style={[s.btn, s.btnPrimary, loading && { opacity: 0.6 }]}
            >
              {loading ? (
                <ActivityIndicator color={theme.colors.bg} size="small" />
              ) : (
                <>
                  <Ionicons name="key" size={14} color={theme.colors.bg} />
                  <Text style={[s.btnText, { color: theme.colors.bg }]}>SYNC STALKER</Text>
                </>
              )}
            </FPressable>
          </View>
        )}

        {loadError ? (
          <View style={s.errorBox} testID="error-msg">
            <Ionicons name="alert-circle" size={14} color={theme.colors.red} />
            <Text style={s.errorText}>{loadError}</Text>
          </View>
        ) : null}

        <Text style={s.footnote}>
          BOOTSTRAPPING MATRIX · CORE ACTIVE · V36.2{"\n"}
          STREAMS: expo-video (HLS .m3u8) · VLC EXTERN · TV D-PAD READY.
        </Text>
      </ScrollView>

      {toast ? (
        <View style={s.toast} testID="toast">
          <Text style={s.toastText}>{toast}</Text>
        </View>
      ) : null}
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
    fontSize: 15,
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
    fontSize: 18,
    letterSpacing: 1,
  },
  statLbl: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 9,
    letterSpacing: 1.5,
    marginTop: 2,
  },
  modeRow: { flexDirection: "row", gap: 8, marginTop: 16 },
  modeBtn: {
    flex: 1,
    height: 48,
    borderWidth: 2,
    borderColor: theme.colors.border,
    borderRadius: 6,
    backgroundColor: theme.colors.bgPanel,
    alignItems: "center",
    justifyContent: "center",
  },
  modeBtnActive: {
    borderColor: theme.colors.accent,
    backgroundColor: "rgba(22, 255, 178, 0.08)",
  },
  modeText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 11,
    letterSpacing: 1,
  },
  modeTextActive: { color: theme.colors.accent },
  formCard: {
    marginTop: 12,
    padding: 14,
    backgroundColor: theme.colors.bgElevated,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 6,
    gap: 8,
  },
  fieldLabel: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 10,
    letterSpacing: 2,
    marginTop: 4,
  },
  input: {
    height: 48,
    borderWidth: 1,
    borderColor: theme.colors.border,
    borderRadius: 4,
    backgroundColor: theme.colors.bg,
    color: theme.colors.text,
    paddingHorizontal: 12,
    fontFamily: theme.font.mono,
    fontSize: 13,
  },
  formHint: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 10,
    lineHeight: 16,
  },
  btn: {
    height: 48,
    borderRadius: 4,
    borderWidth: 2,
    borderColor: theme.colors.accent,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 8,
    marginTop: 6,
    paddingHorizontal: 12,
  },
  btnPrimary: { backgroundColor: theme.colors.accent },
  btnGhost: { backgroundColor: "transparent" },
  btnText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 12,
    letterSpacing: 1.5,
  },
  divider: {
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    marginVertical: 4,
  },
  dividerLine: { flex: 1, height: 1, backgroundColor: theme.colors.border },
  dividerText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textMuted,
    fontSize: 10,
  },
  errorBox: {
    marginTop: 12,
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    padding: 10,
    borderWidth: 1,
    borderColor: theme.colors.red,
    borderRadius: 4,
    backgroundColor: "rgba(255, 77, 109, 0.08)",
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
