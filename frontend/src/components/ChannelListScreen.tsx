import React, { useMemo, useState, useCallback } from "react";
import {
  View,
  Text,
  StyleSheet,
  FlatList,
  Pressable,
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

type Props = {
  kind: "live" | "vod" | "series" | "favorites";
  title: string;
};

export function ChannelListScreen({ kind, title }: Props) {
  const insets = useSafeAreaInsets();
  const router = useRouter();
  const { channels, favorites, toggleFavorite, isFavorite, source, setActiveChannel } = useIPTV();
  const [search, setSearch] = useState("");
  const [activeGroup, setActiveGroup] = useState<string>("ALL");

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

  const onPlay = useCallback(
    (c: Channel) => {
      if (kind === "series" && !c.url) {
        // No direct URL, no episode resolution implemented yet
        return;
      }
      setActiveChannel(c);
      router.push("/player");
    },
    [router, kind, setActiveChannel]
  );

  const renderItem = ({ item, index }: { item: Channel; index: number }) => {
    const fav = isFavorite(item.id);
    return (
      <Pressable
        testID={`channel-card-${item.id}`}
        style={({ pressed }) => [s.card, pressed && s.cardPressed]}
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
          </Text>
        </View>
        <Pressable
          testID={`fav-toggle-${item.id}`}
          hitSlop={10}
          onPress={(e) => {
            e.stopPropagation?.();
            toggleFavorite(item.id);
          }}
          style={s.favBtn}
        >
          <Ionicons
            name={fav ? "star" : "star-outline"}
            size={20}
            color={fav ? theme.colors.amber : theme.colors.textDim}
          />
        </Pressable>
      </Pressable>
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
          <Text style={s.headerCount}>{filtered.length.toString().padStart(4, "0")}</Text>
        </View>
        <Text style={s.headerSub}>
          {source
            ? `${source.type.toUpperCase()} · ACTIVE CACHE`
            : "NO SOURCE — LOAD M3U OR XTREAM"}
        </Text>

        {/* Search */}
        <View style={s.searchRow}>
          <Ionicons name="search" size={16} color={theme.colors.accentDim} />
          <TextInput
            testID="search-input"
            value={search}
            onChangeText={setSearch}
            placeholder="REAL-TIME FILTER..."
            placeholderTextColor={theme.colors.textMuted}
            style={s.searchInput}
            autoCapitalize="none"
            autoCorrect={false}
          />
          {search.length > 0 && (
            <Pressable onPress={() => setSearch("")} hitSlop={10}>
              <Ionicons name="close" size={16} color={theme.colors.textDim} />
            </Pressable>
          )}
        </View>

        {/* Chips */}
        {groups.length > 1 && (
          <View style={s.chipsRow}>
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={s.chipsContent}
            >
              {groups.map((g) => {
                const active = g === activeGroup;
                return (
                  <Pressable
                    key={g}
                    testID={`chip-${g}`}
                    onPress={() => setActiveGroup(g)}
                    style={[s.chip, active && s.chipActive]}
                  >
                    <Text style={[s.chipText, active && s.chipTextActive]} numberOfLines={1}>
                      {g}
                    </Text>
                  </Pressable>
                );
              })}
            </ScrollView>
          </View>
        )}
      </View>

      {/* List */}
      {base.length === 0 ? (
        <View style={s.empty} testID="empty-state">
          <Ionicons name="pulse" size={48} color={theme.colors.accentDim} />
          <Text style={s.emptyTitle}>NO DATA STREAM</Text>
          <Text style={s.emptySub}>
            {kind === "favorites"
              ? "Mark channels with the star to pin them here."
              : "Inject an M3U URL or Xtream credentials from the SRC tab."}
          </Text>
        </View>
      ) : filtered.length === 0 ? (
        <View style={s.empty}>
          <Text style={s.emptyTitle}>NO MATCH</Text>
          <Text style={s.emptySub}>Refine query or category.</Text>
        </View>
      ) : (
        <FlatList
          testID="channel-list"
          data={filtered}
          keyExtractor={(item) => item.id}
          renderItem={renderItem}
          contentContainerStyle={{ paddingHorizontal: 12, paddingTop: 8, paddingBottom: 24 }}
          initialNumToRender={20}
          windowSize={10}
          removeClippedSubviews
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
  searchRow: {
    marginTop: 10,
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    backgroundColor: theme.colors.bgPanel,
    borderColor: theme.colors.border,
    borderWidth: 1,
    paddingHorizontal: 12,
    height: 40,
    borderRadius: 6,
  },
  searchInput: {
    flex: 1,
    color: theme.colors.text,
    fontFamily: theme.font.mono,
    fontSize: 12,
    letterSpacing: 1,
    paddingVertical: 0,
  },
  chipsRow: { height: 56, justifyContent: "center" },
  chipsContent: { gap: 8, paddingVertical: 10, paddingRight: 8 },
  chip: {
    flexShrink: 0,
    height: 36,
    paddingHorizontal: 14,
    borderRadius: 4,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.bgPanel,
    justifyContent: "center",
    minWidth: 60,
  },
  chipActive: {
    borderColor: theme.colors.accent,
    backgroundColor: "rgba(22, 255, 178, 0.08)",
  },
  chipText: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 11,
    letterSpacing: 1,
    textAlign: "center",
  },
  chipTextActive: { color: theme.colors.accent },
  card: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: theme.colors.bgPanel,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: 6,
    padding: 10,
    marginBottom: 8,
    gap: 12,
  },
  cardPressed: { borderColor: theme.colors.accent, backgroundColor: theme.colors.bgElevated },
  logoBox: {
    width: 56,
    height: 56,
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
    fontSize: 13,
    letterSpacing: 0.5,
  },
  cardGroup: {
    color: theme.colors.textDim,
    fontFamily: theme.font.mono,
    fontSize: 10,
    letterSpacing: 1,
    marginTop: 2,
  },
  favBtn: { padding: 8 },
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
    fontSize: 14,
    letterSpacing: 2,
  },
  emptySub: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 11,
    letterSpacing: 1,
    textAlign: "center",
    lineHeight: 18,
  },
});
