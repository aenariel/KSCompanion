# KSCompanion log

Batch history (newest first). Current state and rules live in the project status doc.

## 2026-12-23 — days until, deadline alerts, published short names
- Agenda: second view "Days until" (`upcoming`), main events first; `StatusRow` shared with `EventRow`.
- `Shared.deadlines`: reminders (2 h before by default) per character until marked as done, from the notification or the agenda; a legion pick counts as done. Saved in `picks` as "<deadline id>@<start>" = "done".
- Short names come from events.json (`short`); the fixed list is gone.
- Fix: opening the app applied a new events.json without its kingdom events and legion days (now `withShared`, as in the background check).
- events.json v12 bundled. Model tests 24/24.

## 2026-12-22 — main event on top of each day, periods keep the run
- `CycleEvent.main` (SCHEMA 3 marks the four published ones once); `GlobalRows` shows "Main event" above "Global"; also first in the daily summary.
- `startWithPeriod`: a new published period (or a format reset) keeps the current or next run instead of start mod period.
- events.json v9 bundled. Model tests 22/22.

## 2026-12-03 — app update check
- `data/Updates.kt`: GitHub `releases/latest` (pre-releases excluded), at most once a day (app open and alarms),
  only while the switch is on (default on). Own preferences ("updates"), not in backups.
- New release: one notification (channel "App updates", opens the release page) and an Agenda card until dismissed,
  both once per release. Settings → App updates: switch; while on, always the latest release, its link, "Check now".
- `isNewerRelease` (Format.kt): a -dev build comes before the release of the same number; suffixed tags never count.
- Tests: `releaseVersions` (EngineTest), Paparazzi `updates`. CI only.
- Fix: at 2× text "Check now" broke letter by letter; the update cards use `ButtonRow` (FlowRow, whole buttons wrap).
- Settings button rows (Game events, Notifications, Autostart/Battery/App info, Backup, Log) use `ButtonRow` too.

## 2026-12-03 — alert list fixes, Vikings off, no KSDailyAgenda mentions
- Settings > Reminders: alliance "other times" that were one-offs in the past are left out; with several alliances
  each row shows the alliance (and the date of a one-off), e.g. "Harvest Feast · Ffs · Tue 01/12". Same filter in a
  character's "Notify me about".
- Viking Vengeance switched off by default in the agenda, like Swordland and Tri-Alliance (its alliance times still
  show): `OFF_BY_DEFAULT` + `withAppDefaults` (fresh state, reset formats, new events), schema 2 migration turns it
  off once for existing users. The bundled events.json is unchanged (it mirrors KSDailyAgenda's).
- Developer options: the countdown is in the footer text, not a snackbar (the snackbar covered the line and ate taps).
- "Send the log to Pingu 🐧".
- KSDailyAgenda mentions removed from Game events, Backup, Paste, Agenda and the import error (not public yet);
  Game events says "Found a mistake? Contact the developer (Pingu 🐧)". Importing agenda backups still works.
- Tests: EngineTest updated (Vikings off, schema 2, isPastOneOff). Run in CI only (no kotlinc in the session).

## 2026-12-03 — log behind developer options, "Send log"
- Settings: the Log card (and the events-file line) only shows after 7 taps on the version line
  ("N more tap(s)" toast for the last 3); "Hide developer options" inside the card hides it again (UiPrefs "dev").
- New "Help" card for everyone: "Send the log to Pingu" opens Android's share menu with the log (oldest first),
  app and Android versions on top. Logging itself is unchanged.
- Paparazzi: Help card added to `settingsArena`. Not compiled here (no Android SDK): CI only.

## 2026-12-03 — one-off reminders, automatic star, kingdom event templates
- One-off reminders per day: "+" on each day card; text, UTC time with local preview, lead times (default 15m),
  optional character; edit or delete by tapping the row; notifications; dropped 7 days after their day; in backups.
- `highlight` adds 🌟 automatically; typed stars stripped on load (`withoutTypedStars`).
- `shared.kingdomEvents` (events.json v5) applied on update: same rules as the agenda; undated events show
  "⚠ start date not set" under Kingdoms and nothing in the Agenda.
- Vikings rows show just "Vikings" / "Viking Vengeance" in the Agenda and notifications; Day 1/Day 3 only in settings.
- Local model tests 19/19; import and round-trip checks pass; UI checked in CI with Paparazzi.

## 2026-11 (earlier batches, summarised)
- v0.2.0 / v0.2.1: character dots and bars, short names, Trials table, tab icons, Arena alert (default on, 15m),
  adaptive layouts for large text (Paparazzi snapshots at 360/411 dp, 1.0–2.0×), version in the Settings footer,
  dev builds `<next patch>-dev.N`, exact alarms (notifications were very late with inexact ones).
- Repo renamed KSDailyCompanion → KSCompanion; package id unchanged.
