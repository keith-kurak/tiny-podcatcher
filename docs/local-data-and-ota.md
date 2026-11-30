# Local Data and OTA Updates

How the phone app's on-device data must change so that a JS update can ship over the air (OTA)
safely, and when a change needs a new native runtime instead.

> **Read this before changing anything the phone app stores** — `apps/mobile/src/lib/storage.ts`,
> the shapes in `apps/mobile/src/lib/types.ts`, or files under the app's documents directory.

---

## 1. Why old JS can meet new data

`apps/mobile/app.config.js` sets `runtimeVersion: { policy: "appVersion" }`. Every build with the
same `version` accepts the same OTA updates, so one runtime can run several JS bundles over its
life: the bundle embedded in the binary, and each update published to it.

Local data does not move with the bundle. The key-value store (`expo-sqlite/kv-store`) and the
downloaded episodes live in app data, and they keep whatever the newest bundle wrote. These cases
can then run an **older** bundle against that data:

| Case | What runs next |
|---|---|
| An update is rolled back on EAS (to the embedded bundle, or to an earlier update) | The older bundle |
| An update fails to launch, and expo-updates falls back to the embedded bundle | The embedded bundle |

Android's **Clear storage** is not one of these cases. expo-updates keeps downloaded updates in
`filesDir/.expo-internal`, which is app data, so Clear storage deletes the update and the stored
data together. **Clear cache** deletes neither.

The oldest bundle that can run against your data is the one embedded in the binary for the current
`version`. Design for it.

---

## 2. The rule: additive only

A local data change can ship OTA only when **the oldest bundle on the same runtime still works
correctly with the new data**, and the new bundle works again after that older bundle has run.

Allowed in an OTA:

- A new key.
- A new **optional** field on a stored object. Old code ignores it.
- A new value that old code never reads.

Not allowed in an OTA:

- Removing or renaming a key or a field.
- Changing a field's type, unit, or meaning.
- Rewriting an existing key into a new format ("migrating in place"). Old code then reads the new
  format.
- Adding a value to a field that old code does read and does not tolerate — for example a new
  `DownloadStatus` that old code would treat as an error or drop.
- Moving or renaming downloaded files that old code finds by path.

Also check the other direction. While the older bundle runs, it updates the keys it knows and
ignores the new ones. When the newer bundle returns, its new keys may be out of date. New code must
tolerate that: treat new keys as a cache that can be stale, and prefer values that heal
themselves on the next write.

---

## 3. When the change is not additive: change the native runtime

If a change breaks the rule in section 2, it **must not ship OTA**. Change the native runtime so
that no older bundle can run against the new data:

1. Bump `version` in `apps/mobile/app.config.js` (for example `1.0.3` → `1.0.4`). With the
   `appVersion` policy, the new `version` is a new runtime, and OTA updates for the old runtime
   never reach it. `bun run bump:phone-version` does **not** do this: it changes the Android
   `versionCode`, which is not part of the runtime version.
2. Ship the change in a store build, not an OTA update.
3. Write the migration in the new build. It can assume the data came from an older build, but it
   never has to survive an older bundle afterward.

A native runtime change also means users who have not installed the new binary stay on the old
runtime. They get no further OTA updates until they update from the store.

This is a separate question from the phone ↔ watch contract. A watch contract change follows
`docs/watch-sync.md` § 2 and the watch API version. Local data is phone-only.

---

## 4. Checklist for a change to stored data

- [ ] Every stored key and field the change touches is listed in the ledger below.
- [ ] Only new keys and new optional fields. No removal, rename, retype, or in-place migration.
- [ ] Old code that reads a changed key still behaves correctly.
- [ ] New code tolerates its new keys being stale or orphaned after an older bundle has run.
- [ ] If any box above fails: bump the runtime (section 3) and ship through the store.
- [ ] The ledger and the change log are updated in the same commit.

---

## 5. Ledger of stored keys

All keys are in `expo-sqlite/kv-store`, defined in `apps/mobile/src/lib/storage.ts`. The ledger
starts on 2026-09-26; keys that existed before then are grouped as the baseline.

| Key | Added by | Notes |
|---|---|---|
| `subscriptions`, `downloads`, `watchList`, `episodes:<podcastId>`, `playback:<guid>`, `playbackProgressEpoch`, `wifiOnlyDownloads`, `subscriptionsViewMode`, storage-limit keys, `watchReportedSizes`, `syncPlaybackProgress`, `onboardingSeen` | Baseline | Shapes as in `storage.ts` and `types.ts` on 2026-09-26 |
| `feedMeta:<podcastId>` | #48 | Derived from `episodes:<podcastId>`. Rebuilt from it when missing |
| `subscriptionsSortMode` | #48 | Old code ignores it |
| `subscriptionsShowLatestDates` | #48 | Old code ignores it |
| `autoDownload:<podcastId>` | Auto-download | Per-podcast opt-in, and the last episode handled per destination |
| `autoDownloadedEpisodes` | Background auto-download (runtime 1.0.4) | `{ phone: guid[], watch: guid[] }`. Episodes auto-download added, so pruning removes only those |
| `autoPrunePhone`, `autoPruneWatch` | Background auto-download (runtime 1.0.4) | `'true'`/`'false'`. Absent means on |
| `autoPruneKeepCount` | Background auto-download (runtime 1.0.4) | Integer 1–10. Absent or invalid means 3 |
| `watchEventsSeen` | Watch events (runtime 1.0.4) | `string[]`, ids of watch events already reported as telemetry. Last 200. Old code ignores it |
| `subscriptionsShowAutoDownload` | Auto-download indicator (runtime 1.0.4) | `'true'`/`'false'`. Absent means on. Old code ignores it |

---

## 6. Change log

Newest first. Add an entry for every change to stored data, including the result of the audit.

### 2026-11-29 — Expo SDK 58, runtime 1.0.4 to 1.0.5 (`keith/next-native-release`)

No stored key or shape changed. `version` goes from 1.0.4 to 1.0.5 because the native code
changed: Expo SDK 57 to 58 and React Native 0.86 to 0.88. JS for SDK 58 must never reach a
1.0.4 binary as an OTA update, and JS for SDK 57 must never reach a 1.0.5 binary. Ship it in a
store build. The Data Layer contract did not change, so the watch app needs no new build.

### 2026-11-27 — default watch storage limit 1.5 GB to 2 GB (`keith/next-native-release`)

No stored key or shape changed. `DefaultWatchLimitBytes` applies only when
`watchStorageLimitBytes` is absent. A stored value is not touched. An older bundle on the same
data uses 1.5 GB again for a user who never set a value, which is safe in both directions.

### 2026-11-25 — watch events reported as telemetry (`keith/next-native-release`)

Additive. New key `watchEventsSeen`. No existing key or type changed. The native module
gains one event and one function, which ship in the 1.0.4 binary. JS on an older binary
does not call the function.

### 2026-11-25 — drag to reorder subscriptions (`keith/next-native-release`)

Additive. No new key, and no change of shape.

- `reorderSubscriptions` writes the `subscriptions` array in a new order. The order of that
  array is the "Manual" sort. Older code reads the same array and shows it in that order.
- `subscriptionsSortMode` still stores `unsorted` for the manual order. Only the menu label
  changed, from "Unsorted" to "Manual".
- New dependency `react-native-sortables`. It is JavaScript only. It uses
  `react-native-reanimated` and `react-native-gesture-handler`, which the 1.0.4 binary
  already contains.

### 2026-11-25 — auto-download indicator on the subscriptions tab (`keith/next-native-release`)

Additive. Ships with the 1.0.4 runtime change below.

- New key `subscriptionsShowAutoDownload`. It holds the "Auto-download indicator" choice in
  the view options menu. No existing key or type changed.

### 2026-11-08 — background auto-download and pruning (`keith/next-native-release`)

The stored-data change is additive, but this release **changes the native runtime**:
`version` goes from 1.0.3 to 1.0.4. The reason is native code, not data. The JS imports
`expo-background-task` and `expo-task-manager`, which a 1.0.3 binary does not contain, so
this JS must never reach a 1.0.3 binary as an OTA update. Ship it in a store build.

- New keys `autoDownloadedEpisodes`, `autoPrunePhone`, `autoPruneWatch`,
  `autoPruneKeepCount`. No existing key or type changed.
- `removeFromDownloads` and `removeFromWatchList` now also drop the episode's mark. A mark
  left behind is harmless: pruning drops marks whose episode is no longer present before it
  decides anything.
- A background run writes `downloads`, `watchList`, `episodes:<podcastId>`,
  `feedMeta:<podcastId>` and `autoDownload:<podcastId>` through the existing functions, in
  the existing shapes.
- The app entry moved from `expo-router/entry` to `apps/mobile/index.ts`, which defines the
  background task and then loads `expo-router/entry`.

### 2026-09-26 — auto-download (`keith/auto-download`)

Additive. OTA-safe on the current runtime.

- New key `autoDownload:<podcastId>`. No existing key or type changed.
- Writes `downloads` and `watchList` only through the existing `addToDownloads` and
  `addToWatchList`, in the existing shapes. An older bundle sees an auto-downloaded episode as an
  ordinary manual add.
- An older bundle stops auto-downloading, and it does not remove `autoDownload:<podcastId>` on
  unsubscribe. `addSubscription` now deletes that key, so a resubscribed podcast starts with
  auto-download off, as intended.

### 2026-09-26 — audit of #48 (auto-refresh feeds, newest episode tag)

Additive. OTA-safe on the current runtime.

- New keys `feedMeta:<podcastId>`, `subscriptionsSortMode`, `subscriptionsShowLatestDates`. No
  existing key or type changed. `playback:<guid>` gained an in-memory change listener, but its
  stored shape is unchanged.
- An older bundle does not update `feedMeta` when it fetches a feed, and does not remove it on
  unsubscribe. When the newer bundle returns, `fetchedAt` can only be older than the real fetch,
  so the feed counts as stale and is fetched again, which rewrites `feedMeta`. The newest-episode
  sort and date tag can be wrong until that fetch. This heals itself.
