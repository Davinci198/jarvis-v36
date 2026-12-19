// Visible fallback for expo-router route errors. In release builds React Native
// renders a blank/white screen on an uncaught render error; this component logs
// the error to logcat and shows the message + stack on screen instead.
import React, { useEffect } from "react";
import { ScrollView, StyleSheet, Text, View } from "react-native";
import { theme } from "@/src/theme";
import { log } from "@/src/utils/log";
import { FPressable } from "@/src/components/FPressable";

type Props = {
  error: Error;
  retry?: () => Promise<void> | void;
};

export function RouteErrorBoundary({ error, retry }: Props) {
  useEffect(() => {
    log.error(
      "ROUTE_ERROR_BOUNDARY",
      `message=${error?.message || "unknown"}`,
      error?.stack || ""
    );
  }, [error]);

  return (
    <View style={s.root}>
      <ScrollView contentContainerStyle={s.content}>
        <Text style={s.title}>JARVIS // ROUTE ERROR</Text>
        <Text style={s.msg}>{error?.message || "Unknown error"}</Text>
        <Text style={s.stack}>{String(error?.stack || "").slice(0, 4000)}</Text>
        {retry ? (
          <FPressable
            onPress={() => {
              log.info("ROUTE_ERROR_BOUNDARY", "retry pressed");
              Promise.resolve(retry()).catch((retryError) => {
                log.error("ROUTE_ERROR_BOUNDARY", "retry failed", retryError);
              });
            }}
            style={s.btn}
          >
            <Text style={s.btnText}>REÎNCEARCĂ</Text>
          </FPressable>
        ) : null}
      </ScrollView>
    </View>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: theme.colors.bg },
  content: { padding: 24, paddingTop: 80, gap: 12 },
  title: {
    fontFamily: theme.font.mono,
    color: theme.colors.red,
    fontSize: 16,
    letterSpacing: 2,
  },
  msg: {
    fontFamily: theme.font.mono,
    color: theme.colors.text,
    fontSize: 13,
    lineHeight: 20,
  },
  stack: {
    fontFamily: theme.font.mono,
    color: theme.colors.textDim,
    fontSize: 10,
    lineHeight: 15,
  },
  btn: {
    marginTop: 12,
    alignSelf: "flex-start",
    paddingHorizontal: 16,
    paddingVertical: 12,
    borderWidth: 1,
    borderColor: theme.colors.accent,
    borderRadius: 6,
  },
  btnText: {
    fontFamily: theme.font.mono,
    color: theme.colors.accent,
    fontSize: 12,
    letterSpacing: 1,
  },
});
