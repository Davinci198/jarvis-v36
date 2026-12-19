// Open a stream in an external Android player (VLC first, then chooser).
import { Linking, Platform } from "react-native";
import { log, safeUrl } from "@/src/utils/log";

export const VLC_PACKAGE = "org.videolan.vlc";

type LaunchResult = { launched: boolean; error?: string };

const ACTION_VIEW = "android.intent.action.VIEW";

function launchAndroidIntent(url: string, packageName?: string, timeoutMs = 900): Promise<LaunchResult> {
  log.info(
    "INTENT_LAUNCH",
    `package=${packageName || "(chooser)"}`,
    `url=${safeUrl(url)}`,
    `timeoutMs=${timeoutMs}`
  );
  return new Promise((resolve) => {
    let settled = false;
    const finish = (result: LaunchResult) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      log.info(
        "INTENT_RESULT",
        `package=${packageName || "(chooser)"}`,
        `launched=${String(result.launched)}`,
        result.error || ""
      );
      resolve(result);
    };
    // If no rejection arrives quickly, the player is opening (the native
    // promise resolves only when the user comes back to our app).
    const timer = setTimeout(() => finish({ launched: true }), timeoutMs);

    const params: Record<string, unknown> = { data: url };
    if (packageName) params.packageName = packageName;

    // Lazy require: keeps web/Expo Go imports from crashing when the native module is absent.
    import("expo-intent-launcher")
      .then((IntentLauncher) =>
        IntentLauncher.startActivityAsync(ACTION_VIEW as any, params as any)
      )
      .then(() => finish({ launched: true }))
      .catch((error: any) => finish({ launched: false, error: String(error?.message || error) }));
  });
}

async function openViaLinking(url: string): Promise<LaunchResult> {
  log.info("LINKING_OPEN", safeUrl(url));
  try {
    await Linking.openURL(url);
    return { launched: true };
  } catch (error: any) {
    log.error("LINKING_OPEN_ERR", error);
    return { launched: false, error: String(error?.message || error) };
  }
}

/** Try to open the stream directly in VLC; fall back to the system chooser. */
export async function openInVlc(url: string): Promise<LaunchResult> {
  if (!url) return { launched: false, error: "Nu există un stream de redat." };
  if (Platform.OS !== "android") return openViaLinking(url);

  const direct = await launchAndroidIntent(url, VLC_PACKAGE);
  if (direct.launched) return direct;
  const chooser = await launchAndroidIntent(url);
  if (chooser.launched) return chooser;
  return openViaLinking(url);
}

/** Let Android offer every installed player that can handle the stream. */
export async function openWithChooser(url: string): Promise<LaunchResult> {
  if (!url) return { launched: false, error: "Nu există un stream de redat." };
  if (Platform.OS !== "android") return openViaLinking(url);
  const chooser = await launchAndroidIntent(url);
  if (chooser.launched) return chooser;
  return openViaLinking(url);
}
