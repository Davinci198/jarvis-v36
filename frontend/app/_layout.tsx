import { Stack } from "expo-router";
import * as SplashScreen from "expo-splash-screen";
import { useEffect } from "react";
import { useFonts } from "expo-font";
import { Ionicons } from "@expo/vector-icons";
import { StatusBar } from "expo-status-bar";
import { AppState } from "react-native";
import { SafeAreaProvider } from "react-native-safe-area-context";
import { GestureHandlerRootView } from "react-native-gesture-handler";

import { useIconFonts } from "@/src/hooks/use-icon-fonts";
import { IPTVProvider } from "@/src/store/iptv-store";
import { RouteErrorBoundary } from "@/src/components/RouteErrorBoundary";
import { log } from "@/src/utils/log";

// Log every uncaught JS error to logcat before the default handler runs.
type GlobalWithErrorUtils = typeof globalThis & {
  __jarvisErrorHandlerInstalled?: boolean;
  ErrorUtils?: {
    getGlobalHandler?: () => (error: Error, isFatal?: boolean) => void;
    setGlobalHandler?: (handler: (error: Error, isFatal?: boolean) => void) => void;
  };
};
const globalWithErrors = globalThis as GlobalWithErrorUtils;
if (globalWithErrors.ErrorUtils?.setGlobalHandler && !globalWithErrors.__jarvisErrorHandlerInstalled) {
  globalWithErrors.__jarvisErrorHandlerInstalled = true;
  const previousHandler = globalWithErrors.ErrorUtils.getGlobalHandler?.();
  globalWithErrors.ErrorUtils.setGlobalHandler((error, isFatal) => {
    log.error("JS_FATAL", `fatal=${String(Boolean(isFatal))}`, error);
    previousHandler?.(error, isFatal);
  });
}

log.info("BOOT", "root layout module loaded");

// Keep the native splash visible from cold start until icon fonts register.
// Required because @expo/vector-icons' componentDidMount fallback fires
// Font.loadAsync against a broken vendor path if any <Icon> mounts before
// the family is registered — which throws on Android Expo Go.
SplashScreen.preventAutoHideAsync();

export function ErrorBoundary({ error, retry }: { error: Error; retry: () => Promise<void> }) {
  return <RouteErrorBoundary error={error} retry={retry} />;
}

export default function RootLayout() {
  const [iconsLoaded, iconsError] = useIconFonts();
  const [monoLoaded, monoError] = useFonts({
    SpaceMono: require("../assets/fonts/SpaceMono-Regular.ttf"),
    ...Ionicons.font,
  });

  const loaded = iconsLoaded && monoLoaded;
  const error = iconsError || monoError;

  useEffect(() => {
    log.info(
      "BOOT",
      `fonts iconsLoaded=${String(iconsLoaded)} monoLoaded=${String(monoLoaded)} error=${String(Boolean(error))}`
    );
    if (iconsError) log.error("BOOT", "icon fonts error", iconsError);
    if (monoError) log.error("BOOT", "mono fonts error", monoError);
  }, [iconsLoaded, monoLoaded, error, iconsError, monoError]);

  useEffect(() => {
    if (loaded || error) {
      log.info("BOOT", "splash hide");
      SplashScreen.hideAsync();
    }
  }, [loaded, error]);

  useEffect(() => {
    const subscription = AppState.addEventListener("change", (state) => {
      log.info("APP_STATE", state);
    });
    return () => subscription.remove();
  }, []);

  if (!loaded && !error) return null;

  return (
    <GestureHandlerRootView style={{ flex: 1, backgroundColor: "#020608" }}>
      <SafeAreaProvider>
        <IPTVProvider>
          <StatusBar style="light" />
          <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: "#020608" } }}>
            <Stack.Screen name="index" />
            <Stack.Screen name="(tabs)" />
            <Stack.Screen
              name="player"
              options={{ presentation: "fullScreenModal", animation: "fade" }}
            />
          </Stack>
        </IPTVProvider>
      </SafeAreaProvider>
    </GestureHandlerRootView>
  );
}
