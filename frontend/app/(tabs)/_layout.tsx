import { Tabs } from "expo-router";
import { Ionicons } from "@expo/vector-icons";
import { useEffect } from "react";
import { Platform, View, StyleSheet } from "react-native";
import { theme } from "@/src/theme";
import { FPressable } from "@/src/components/FPressable";
import { log } from "@/src/utils/log";

export default function TabsLayout() {
  useEffect(() => {
    log.info("TABS_LAYOUT", "mounted");
  }, []);
  return (
    <Tabs
      // Keep inactive tabs as plain React Native views (display:none) instead of
      // detaching native RNScreens fragments. On Android Fabric, detaching a tab
      // could leave its content area blank/white after switching tabs or resuming.
      detachInactiveScreens={false}
      screenOptions={({ route }) => ({
        headerShown: false,
        sceneStyle: { backgroundColor: theme.colors.bg },
        tabBarHideOnKeyboard: true,
        tabBarActiveTintColor: theme.colors.accent,
        tabBarInactiveTintColor: theme.colors.textDim,
        tabBarStyle: {
          backgroundColor: theme.colors.bgPanel,
          borderTopColor: theme.colors.border,
          borderTopWidth: 1,
          height: Platform.OS === "ios" ? 88 : 68,
          paddingBottom: Platform.OS === "ios" ? 28 : 8,
          paddingTop: 8,
        },
        tabBarLabelStyle: {
          fontFamily: theme.font.mono,
          fontSize: 11,
          letterSpacing: 1,
        },
        tabBarButton: (props: any) => (
          <FPressable
            {...props}
            focusScale={1.06}
            style={[props.style, s.tabBtn]}
          />
        ),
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
  tabBtn: {
    borderWidth: 2,
    borderColor: "transparent",
    borderRadius: 8,
  },
  iconWrap: {
    padding: 4,
    borderRadius: 6,
  },
  iconWrapActive: {
    backgroundColor: "rgba(22, 255, 178, 0.12)",
  },
});
