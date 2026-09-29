# Upstream Synchronization Protocol & Maintenance Guide

## Overview
`elementx-beep` is a downstream fork of [Element X Android](https://github.com/element-hq/element-x-android) (`main` branch) enriched with Beeper bridge features, merged contacts, fake DM detection, AI summarization, sticker packs, and virtual spaces.

This document establishes the official protocol to keep `elementx-beep` updated with `upstream/main` safely, quickly, and predictably.

---

## Golden Rules for Merging Upstream

1. **Prioritize Upstream Main**:
   When Element X refactors or introduces new patterns (such as Compose Html renderer, Settings restructuring, Metro DI updates, or Appyx navigation changes), **always adopt upstream's implementation** rather than holding onto obsolete local workarounds.

2. **Isolate Beeper Logic in `features/beeperbridge`**:
   Keep all core Beeper logic inside `features/beeperbridge/{api,impl,test}`. In existing Element X files, only add minimal integration hooks (e.g. extension functions, presenter delegates, UI injection points).

3. **Never Manually Re-implement Core Upstream Changes**:
   Let `upstream/main` drive dependency updates (`matrix-rust-sdk`, AndroidX, Compose, Kotlin).

4. **Never Fight Auto-Generated Files**:
   Localazy translations (`translations.xml`, `localazy.xml`) and UI test snapshot PNGs should always be accepted from `--theirs` (upstream). Custom English strings go exclusively in `libraries/ui-strings/src/main/res/values/temporary.xml`.

---

## Step-by-Step Update Protocol

### Automated Sync

Run the sync script:
```bash
./tools/sync-upstream.sh
```

This script:
1. Verifies your working directory is clean.
2. Fetches the latest commits and release tags from `upstream/main`.
3. Initiates a non-fast-forward merge.
4. Automatically accepts upstream screenshots and Localazy translation files.
5. Lists remaining conflicted files with guidance.

---

### Manual Conflict Resolution Cheat Sheet

When manual conflicts occur, they usually fall into these 4 areas:

#### 1. `libraries/ui-strings/.../temporary.xml`
- Combine upstream new strings with Beeper custom strings (prefixed with `beeper_`, `sticker_`, `summary_`).

#### 2. `features/home/impl/` (Room List, Spaces, Top Bar)
- **Spaces**: Element X uses `HomeSpacesState` / `HomeSpacesPresenter`. Beeper adds virtual network spaces (`ALL`, `FAVORITES`, `WHATSAPP`, `TELEGRAM`, etc.). Preserve the `BeeperBridgeService` filtering in `RoomListPresenter` and `RoomListRoomSummaryFactory`.
- **Merged Contacts**: In `RoomListRoomSummaryFactory`, preserve `MergedContact` resolution and avatar badges.

#### 3. `features/messages/impl/` (Timeline, Composer)
- **Timeline**: Use upstream's Compose `HtmlMessageContent` renderer. For Beeper quick action buttons (WhatsApp / Instagram view once, call prompts), hook them into `TimelineItemTextView` alongside the content.
- **Composer**: Keep Beeper stickers button and `BeeperBridgeService` attachments. If upstream updates `ContentScannerService.scan()` or `DraftService`, follow upstream's updated method signatures.
- **Switcher**: Keep `MergedContactSwitcher` in `MessagesViewComposerBottomSheetContents`.

#### 4. `features/preferences/impl/` (Settings)
- Element X periodically updates settings sections. Beeper adds a `PreferenceCategory("Beeper")` with bridge status, manual read receipts, and labs toggles. Re-hook this category into `PreferencesRootView` and `PreferencesFlowNode`.

---

## Verification & Deployment Checklist

After resolving conflicts:
```bash
# 1. Verify Kotlin compilation
./gradlew compileGplayDebugKotlin

# 2. Build Debug APK
./gradlew assembleGplayDebug

# 3. Commit the merge
git commit -m "Merge Element X upstream/main (vXX.XX.X) into main"

# 4. Install on connected phone
adb install -r app/build/outputs/apk/gplay/debug/app-gplay-arm64-v8a-debug.apk

# 5. Launch & smoke test
adb shell am start -n io.element.android.x.debug/io.element.android.x.MainActivity
```
