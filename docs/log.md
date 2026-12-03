# KSCompanion log

Batch history (newest first). Current state and rules live in the project status doc.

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
