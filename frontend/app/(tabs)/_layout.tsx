import { Tabs } from "expo-router";
import { Ionicons } from "@expo/vector-icons";
import { Platform, View, Text, StyleSheet } from "react-native";
import { theme } from "@/src/theme";

export default function TabsLayout() {
  return (
    <Tabs
      screenOptions={({ route }) => ({
        headerShown: false,
        tabBarActiveTintColor: theme.colors.accent,
        tabBarInactiveTintColor: theme.colors.textDim,
        tabBarStyle: {
          backgroundColor: theme.colors.bgPanel,
          borderTopColor: theme.colors.border,
          borderTopWidth: 1,
          height: Platform.OS === "ios" ? 88 : 64,
          paddingBottom: Platform.OS === "ios" ? 28 : 8,
          paddingTop: 8,
        },
        tabBarLabelStyle: {
          fontFamily: theme.font.mono,
          fontSize: 10,
          letterSpacing: 1,
        },
        tabBarIcon: ({ color, size, focused }) => {
          const icons: Record<string, keyof typeof Ionicons.glyphMap> = {
            live: "radio",
            vod: "film",
            series: "tv",
            favorites: "star",
            sources: "settings",
          };
          const name = icons[route.name] || "ellipse";
          return (
            <View style={[s.iconWrap, focused && s.iconWrapActive]}>
              <Ionicons name={name} size={size - 2} color={color} />
            </View>
          );
        },
      })}
    >
      <Tabs.Screen name="live" options={{ title: "LIVE" }} />
      <Tabs.Screen name="vod" options={{ title: "VOD" }} />
      <Tabs.Screen name="series" options={{ title: "SERIES" }} />
      <Tabs.Screen name="favorites" options={{ title: "FAVS" }} />
      <Tabs.Screen name="sources" options={{ title: "SRC" }} />
    </Tabs>
  );
}

const s = StyleSheet.create({
  iconWrap: {
    padding: 4,
    borderRadius: 6,
  },
  iconWrapActive: {
    backgroundColor: "rgba(22, 255, 178, 0.12)",
  },
});
