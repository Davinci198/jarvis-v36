// Pressable with a clear focus ring for Android TV / D-pad navigation.
import React, { useState } from "react";
import { Pressable, PressableProps, StyleProp, ViewStyle } from "react-native";
import { theme } from "@/src/theme";

type FPressableProps = Omit<PressableProps, "style"> & {
  style?: StyleProp<ViewStyle> | ((state: { pressed: boolean }) => StyleProp<ViewStyle>);
  focusScale?: number;
  children?: React.ReactNode;
};

export function FPressable({
  style,
  onFocus,
  onBlur,
  focusScale = 1.02,
  focusable = true,
  ...rest
}: FPressableProps) {
  const [focused, setFocused] = useState(false);
  return (
    <Pressable
      {...rest}
      focusable={focusable}
      onFocus={(event) => {
        setFocused(true);
        onFocus?.(event);
      }}
      onBlur={(event) => {
        setFocused(false);
        onBlur?.(event);
      }}
      style={({ pressed }) => [
        typeof style === "function" ? style({ pressed }) : style,
        pressed && { opacity: 0.85 },
        focused && {
          borderColor: theme.colors.focus,
          borderWidth: 2,
          transform: [{ scale: focusScale }],
          shadowColor: theme.colors.accent,
          shadowOpacity: 0.9,
          shadowRadius: 12,
          shadowOffset: { width: 0, height: 0 },
          elevation: 10,
        },
      ]}
    >
      {rest.children}
    </Pressable>
  );
}
