# Home Dashboard + Continue Watching Implementation Plan

> For agentic workers: execute task-by-task, tracking checkboxes.

**Goal:** Add an additive "Home" screen with Continue Watching / Recently watched / Favorites / Live rows and a resume prompt in the player, without changing existing Live, seek bar, or long-OK behavior.

**Architecture:** Pure `HomeFeed` helpers derive rows from existing `SourceState`; `ImHomeScreen` renders them with D-pad manual focus and reuses existing history resolution. PlayerScreen replaces silent resume seek with an overlay asking Continue / Start over.

**Tech Stack:** Kotlin, Jetpack Compose, JUnit.

## Global Constraints
- No changes to existing movie short-OK bar, repeated-Right seek, or long-OK previous-channel/channel-menu behavior.
- Default start route remains LIVE.
- UI strings in both `values` and `values-ro`; no banned player name.
- Build/tests only in GitHub CI.

## Tasks
- [ ] Task 1: `HomeFeed` pure helpers + tests (`HomeFeedTest`).
- [ ] Task 2: New `ImHomeScreen` composable + `ImRoute.HOME` + side menu entry + strings.
- [ ] Task 3: Player resume prompt overlay (Continue from saved position / Start over), keep saved position semantics.
- [ ] Task 4: CI green, PR, Suricode scan clean, merge, install if asked.
