// Adds package-visibility queries for external players so Android 11+ / TV
// boxes can launch VLC, MX Player, Kodi or Just Player, and makes sure TV
// boxes without a touchscreen can install the app.
const { withAndroidManifest } = require("expo/config-plugins");

const PLAYER_PACKAGES = [
  "org.videolan.vlc",
  "com.mxtech.videoplayer.ad",
  "com.mxtech.videoplayer.pro",
  "org.xbmc.kodi",
  "com.brouken.player",
];

module.exports = function withJarvisAndroid(config) {
  return withAndroidManifest(config, (cfg) => {
    const manifest = cfg.modResults.manifest;

    if (!manifest.queries) manifest.queries = [];
    if (manifest.queries.length === 0) manifest.queries.push({});
    const queries = manifest.queries[0];

    queries.package = queries.package || [];
    const existingPackages = new Set(
      queries.package.map((entry) => entry && entry.$ && entry.$["android:name"])
    );
    for (const name of PLAYER_PACKAGES) {
      if (!existingPackages.has(name)) {
        queries.package.push({ $: { "android:name": name } });
      }
    }

    queries.intent = queries.intent || [];
    const hasViewIntent = queries.intent.some(
      (entry) =>
        entry.action &&
        entry.action.some((a) => a.$ && a.$["android:name"] === "android.intent.action.VIEW")
    );
    if (!hasViewIntent) {
      queries.intent.push({
        action: [{ $: { "android:name": "android.intent.action.VIEW" } }],
        data: [
          { $: { "android:scheme": "http" } },
          { $: { "android:scheme": "https" } },
        ],
      });
    }

    manifestsFeatures(manifest);
    return cfg;
  });
};

function manifestsFeatures(manifest) {
  const features = manifest["uses-feature"] || [];
  const ensure = (name, required) => {
    const existing = features.find((f) => f.$ && f.$["android:name"] === name);
    if (existing) {
      existing.$["android:required"] = String(required);
    } else {
      features.push({ $: { "android:name": name, "android:required": String(required) } });
    }
  };
  ensure("android.hardware.touchscreen", false);
  ensure("android.software.leanback", false);
  manifest["uses-feature"] = features;
}
