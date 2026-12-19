import React, { useEffect, useMemo, useState } from "react";
import {
  View,
  Text,
  StyleSheet,
  FlatList,
  TextInput,
  ScrollView,
  ActivityIndicator,
} from "react-native";
import { useRouter } from "expo-router";
import { Ionicons } from "@expo/vector-icons";
import { Image as ExpoImage } from "expo-image";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { theme } from "@/src/theme";
import { useIPTV, Channel } from "@/src/store/iptv-store";
import { FPressable } from "@/src/components/FPressable";
import { log } from "@/src/utils/log";

type Props = {
  kind: "live" | "vod" | "series" | "favorites";
  title: string;
};

export function ChannelListScreen({ kind, title }: Props) {
  const insets = useSafeAreaInsets();
  const router = useRouter();
  const { channels, favorites, toggleFavorite, isFavorite, source, loading, setActiveChannel } =
    useIPTV();
  const [search, setSearch] = useState("");
  const [searchFocused, setSearchFocused] = useState(false);
  const [activeGroup, setActiveGroup] = useState<string>("ALL");
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    log.info(
      "CHANNEL_SCREEN",
      "mounted",
      `kind=${kind}`,
      `channels=${channels.length}`,
      `source=${source ? source.type : "none"}`
    );
    return () => {
      log.info("CHANNEL_SCREEN", "unmounted", `kind=${kind}`);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [kind]);

  const showNotice = (message: string) => {
    log.info("CHANNEL_NOTICE", message);
    setNotice(message);
    setTimeout(() => setNotice(null), 3000);
  };

  const base = useMemo(() => {
    if (kind === "favorites") {
      return channels.filter((c) => favorites.includes(c.id));
    }
    return channels.filter((c) => c.kind === kind);
  }, [channels, favorites, kind]);

  const groups = useMemo(() => {
    const set = new Set<string>();
    base.forEach((c) => c.group && set.add(c.group));
    return ["ALL", ...Array.from(set).sort()];
  }, [base]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return base.filter((c) => {
      if (activeGroup !== "ALL" && c.group !== activeGroup) return false;
      if (q && !c.name.toLowerCase().includes(q)) return false;
      return true;
    });
  }, [base, search, activeGroup]);

  const onPlay = (c: Channel) => {
    log.info(
      "CHANNEL_PLAY_PRESS",
      `name=${c.name}`,
      `kind=${c.kind}`,
      `hasUrl=${String(Boolean(c.url))}`,
      `hasCmd=${String(Boolean(c.cmd))}`
    );
    if (!c.url && !c.cmd) {
      if (c.kind === "series") {
        showNotice(`„${c.name}” — seriile nu au episoade încă. Alege Live sau VOD.`);
      } else {
        showNotice(`„${c.name}” nu are un stream valid.`);
      }
      return;
    }
    setActiveChannel(c);
    router.push("/player");
  };

  const renderItem = ({ item, index }: { item: Channel; index: number }) => {
    const fav = isFavorite(item.id);
    return (
      <FPressable
        testID={`channel-card-${item.id}`}
        style={s.card}
        focusScale={1.015}
        onPress={() => onPlay(item)}
      >
        <View style={s.logoBox}>
          {item.logo ? (
            <ExpoImage source={{ uri: item.logo }} style={s.logo} contentFit="contain" />
          ) : (
            <Ionicons name="tv-outline" size={28} color={theme.colors.accentDim} />
          )}
          <View style={s.indexTag}>
            <Text style={s.indexText}>{String(index + 1).padStart(3, "0")}</Text>
          </View>
        </View>
        <View style={s.cardBody}>
          <Text style={s.cardName} numberOfLines={1}>
            {item.name}
          </Text>
          <Text style={s.cardGroup} numberOfLines={1}>
            {item.group || "UNCATEGORIZED"}
            {item.kind === "series" && !item.url ? " · EPISODES N/A" : ""}
          </Text>
        </View>
        <FPressable
          testID={`fav-toggle-${item.id}`}
          hitSlop={10}
          focusScale={1.1}
          onPress={(e) => {
            e.stopPropagation?.();
            toggleFavorite(item.id);
          }}
          style={s.favBtn}
        >
          <Ionicons
            name={fav ? "star" : "star-outline"}
            size={22}
            color={fav ? theme.colors.amber : theme.colors.textDim}
          />
        </FPressable>
      </FPressable>
    );
  };

  return (
    <View style={[s.root, { paddingTop: insets.top }]}>
      {/* Sticky Header */}
      <View style={s.header}>
        <View style={s.headerRow}>
          <View style={s.statusDot} />
          <Text style={s.headerTitle} testID="screen-title">
            JARVIS // {title}
          </Text>
          {loading ? <ActivityIndicator size="small" color={theme.colors.accent} /> : null}
          <Text style={s.headerCount}>{filtered.length.toString().padStart(4, "0")}</Text>
        </View>
        <Text style={s.headerSub}>
          {source
            ? `${source.type.toUpperCase()} · ACTIVE CACHE`
            : "NO SOURCE — LOAD M3U / XTREAM / STALKER IN SRC"}
        </Text>

        {/* Search */}
        <View style={[s.searchRow, searchFocused && s.searchRowFocused]}>
          <Ionicons name="search" size={18} color={theme.colors.accentDim} />
          <TextInput
            testID="search-input"
            value={search}
            onChangeText={setSearch}
            onFocus={() => setSearchFocused(true)}
            onBlur={() => setSearchFocused(false)}
            placeholder="REAL-TIME FILTER..."
            placeholderTextColor={theme.colors.textMuted}
            style={s.searchInput}
            autoCapitalize="none"
            autoCorrect={false}
          />
          {search.length > 0 ? (
            <FPressable onPress={() => setSearch("")} hitSlop={10} style={s.iconTap}>
              <Ionicons name="close" size={18} color={theme.colors.textDim} />
            </FPressable>
          ) : null}
        </View>

        {/* Chips */}
        {groups.length > 1 ? (
          <View style={s.chipsRow}>
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={s.chipsContent}
            >
              {groups.map((g) => {
                const active = g === activeGroup;
                return (
                  <FPressable
                    key={g}
                    testID={`chip-${g}`}
                    onPress={() => setActiveGroup(g)}
                    style={[s.chip, active && s.chipActive]}
                  >
                    <Text style={[s.chipText, active && s.chipTextActive]} numberOfLines={1}>
                      {g}
                    </Text>
                  </FPressable>
                );
              })}
            </ScrollView>
          </View>
        ) : null}
      </View>

      {notice ? (
        <View style={s.notice}>
          <Ionicons name="information-circle" size={16} color={theme.colors.amber} />
          <Text style={s.noticeText}>{notice}</Text>
        </View>
      ) : null}

      {/* List */}
      {base.length === 0 ? (
        <View style={s.empty} testID="empty-state">
          <Ionicons name="pulse" size={48} color={theme.colors.accentDim} />
          <Text style={s.emptyTitle}>NO DATA STREAM</Text>
          <Text style={s.emptySub}>
            {kind === "favorites"
              ? "Apasă steaua pe un canal ca să-l fixezi aici."
              : "Mergi în tab-ul SRC și încarcă o sursă M3U, Xtream sau Stalker (MAC)."}
          </Text>
        </View>
      ) : filtered.length === 0 ? (
        <View style={s.empty}>
          <Text style={s.emptyTitle}>NO MATCH</Text>
          <Text style={s.emptySub}>Schimbă căutarea sau categoria.</Text>
        </View>
      ) : (
        <FlatList
          testID="channel-list"
          data={filtered}
          keyExtractor={(item) => item.id}
          renderItem={renderItem}
          contentContainerStyle={{ paddingHorizontal: 12, paddingTop: 8, paddingBottom: 32 }}
          initialNumToRender={20}
          windowSize={10}
          removeClippedSubviews={false}
          keyboardShouldPersistTaps="handled"
        />
      )}
    </View>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: theme.colors.bg },
  header: {
    paddingHorizontal: 16,
    paddingBottom: 8,
    borderBottomWidth: 1,
    borderBottomColor: theme.colors.border,
    backgroundColor: theme.colors.bg,
  },
  headerRow: { flexDirection: "row", alignItems: "center", gap: 8, marginTop: 6 },
  statusDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: theme.colors.accent,
    shadowColor: theme.colors.accent,
    shadowOpacity: 1,
    shadowRadius: 6,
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
    fontSize: 13,
    letterSpacing: 1,
  },
  headerSub: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 10,
    letterSpacing: 1,
    marginTop: 4,
  },
  searchRow: {
    marginTop: 10,
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    backgroundColor: theme.colors.bgPanel,
    borderColor: theme.colors.border,
    borderWidth: 1,
    paddingHorizontal: 12,
    height: 46,
    borderRadius: 6,
  },
  searchRowFocused: {
    borderColor: theme.colors.focus,
    borderWidth: 2,
  },
  searchInput: {
    flex: 1,
    color: theme.colors.text,
    fontFamily: theme.font.mono,
    fontSize: 13,
    letterSpacing: 1,
    paddingVertical: 0,
  },
  iconTap: { padding: 4, borderWidth: 2, borderColor: "transparent", borderRadius: 4 },
  chipsRow: { height: 58, justifyContent: "center" },
  chipsContent: { gap: 8, paddingVertical: 10, paddingRight: 8 },
  chip: {
    flexShrink: 0,
    height: 40,
    paddingHorizontal: 16,
    borderRadius: 4,
    borderWidth: 2,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.bgPanel,
    justifyContent: "center",
    minWidth: 64,
  },
  chipActive: {
    borderColor: theme.colors.accent,
    backgroundColor: "rgba(22, 255, 178, 0.08)",
  },
  chipText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 12,
    letterSpacing: 1,
    textAlign: "center",
  },
  chipTextActive: { color: theme.colors.accent },
  notice: {
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    marginHorizontal: 12,
    marginTop: 8,
    paddingHorizontal: 12,
    paddingVertical: 8,
    borderWidth: 1,
    borderColor: theme.colors.amber,
    borderRadius: 6,
    backgroundColor: "rgba(245, 199, 66, 0.08)",
  },
  noticeText: {
    flex: 1,
    fontFamily: theme.font.mono,
    fontSize: 11,
    color: theme.colors.amber,
  },
  card: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: theme.colors.bgPanel,
    borderColor: theme.colors.border,
    borderWidth: 2,
    borderRadius: 6,
    padding: 10,
    marginBottom: 8,
    gap: 12,
  },
  logoBox: {
    width: 60,
    height: 60,
    borderRadius: 4,
    backgroundColor: theme.colors.bg,
    borderColor: theme.colors.border,
    borderWidth: 1,
    alignItems: "center",
    justifyContent: "center",
    overflow: "hidden",
  },
  logo: { width: "100%", height: "100%" },
  indexTag: {
    position: "absolute",
    top: 2,
    left: 2,
    backgroundColor: "rgba(2,6,8,0.8)",
    paddingHorizontal: 3,
    borderRadius: 2,
  },
  indexText: {
    fontFamily: theme.font.mono,
    fontSize: 8,
    color: theme.colors.accent,
    letterSpacing: 1,
  },
  cardBody: { flex: 1 },
  cardName: {
    color: theme.colors.text,
    fontFamily: theme.font.mono,
    fontSize: 15,
    letterSpacing: 0.5,
  },
  cardGroup: {
    color: theme.colors.textDim,
    fontFamily: theme.font.mono,
    fontSize: 11,
    letterSpacing: 1,
    marginTop: 2,
  },
  favBtn: {
    padding: 8,
    borderWidth: 2,
    borderColor: "transparent",
    borderRadius: 6,
  },
  empty: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    gap: 12,
    paddingHorizontal: 32,
  },
  emptyTitle: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 16,
    letterSpacing: 2,
  },
  emptySub: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 12,
    letterSpacing: 1,
    textAlign: "center",
    lineHeight: 20,
  },
});
