# KSCompanion

Personal Android companion for Kingshot: reminds you of recurring events for each of your characters,
with reminder times you choose (e.g. 12 h and 2 h before). Everything stays on the phone; no account, no server.

- **Characters**: several per phone, each in an alliance (alliance → kingdom).
- **Legions**: on Swordland / Tri-Alliance registration days the app asks which legion each character is in
  (notification buttons *Legion 1 / Legion 2 / Not playing*), then reminds you before that legion's battle.
  A "usual legion" per character covers the weeks you don't answer.
- **Votes and registrations**: reminds you before the Swordland and Tri-Alliance votes and legion registrations and the
  Alliance Championship registration close (2 h before by default), until you mark each character as done.
- **Days until**: a second agenda view with the days left until every event, main ones first.
- **Times are UTC** (game time), always shown with your local time next to them.
- **Alliances** (3-character tags) hold the times: legion hours, Bear Traps…
- **Kingdoms** (#number) hold the dates of their own rotating events (Fishing, Desert Trial / Champion's Way,
  Mystic Divination, Cesares Fury…) and one-off events; every alliance in the kingdom follows them.
- Each character shows as `Name (Tag, #kingdom)` with its own colour. Game-only icons (private-use characters)
  are shown as emoji in the app.
- Optional **daily summary** notification with the day's events.
- **Viking Vengeance**: alliance event hours on days 1 and 3 (set per alliance; no reminder until set).
- **Sanctuary & Fortress** battles every Friday: pick the alliance's hours among the voted slots (3, 9, 13, 14, 17 UTC)
  from the agenda; shown as "time TBD" until then.
- **Agenda**: global events once, then each kingdom's own events, then the times; the last day of an event stands out.
- **Eternity's Reach**: each character picks a slot (2, 5, 11, 14, 16, 18, 21 UTC); asked the day before, then reminded.
- **One-off reminders**: the "+" on a day card adds a reminder for that day (text, UTC time, how long before,
  optional character); tap it to edit or delete. Dropped 7 days after its day.
- **Mystic Trials** of the day with their troop ratio (from the agenda's list).
- From `events.json` (when published there): Mystic Trials, the possible hours of Eternity's Reach and of the
  Friday battles, and the legion registration and battle days, and the closing times of votes and registrations — see the KSDailyAgenda README.
- Event options from `events.json`: `days` (which days of the event to show), `lastDay` (mark the last day),
  `highlight` (the event stands out and gets a 🌟). Accent colour is set in Settings → Appearance (blue by default).
- **Settings → Reset**: reset event formats (global list as published, kingdom events to their default format,
  dates kept) or erase all data.

## Install

[**Add to Obtainium**](http://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/aenariel/KSCompanion)
(installs from the GitHub releases and keeps the app updated), or download the APK from the latest
[release](https://github.com/aenariel/KSCompanion/releases/latest).

## Shared data with KSDailyAgenda

Same model as [KSDailyAgenda](https://github.com/aenariel/KSDailyAgenda):

- The fixed 28-day cycle comes from `https://aenariel.github.io/KSDailyAgenda/events.json`
  (checked when the app opens and in the background at most every 12 h; a bundled copy in
  `app/src/main/assets/events.json` is used offline).
  Bump `version` there and the app picks it up, keeping each user's on/off choices.
  `shared.kingdomEvents` holds the kingdom event formats: existing events take the new format and keep their dates;
  a new one is added to every kingdom without a date ("⚠ start date not set") and shows only once a date is set.
- Rules are the agenda's: `every` (date + every N days), `event` (event id, day from..to, `unless`), `weekday`, `date`.
  `model/Engine.kt` is a direct port of `cycleHit` / `ruleHits`; `EngineTest` checks it against known dates.
- *Settings → Import* reads an agenda backup ("Download settings", "Show everything" or "Show this alliance"):
  its alliances and kingdoms are added; characters, picks and settings stay.

## How reminders work

One inexact alarm is set for the next notification (no exact-alarm permission). When it fires, everything due
since the last firing is posted and the next alarm is set. Boot, app update and time-zone changes re-plan it.
On Xiaomi/HyperOS turn on *Autostart* and set battery to *No restrictions* (buttons in Settings).
*Settings → Log* shows what was planned and fired (also in logcat, tag `KSDC`).

## Build

GitHub Actions builds a signed APK on every push to `main`/`dev` (artifact) and publishes a release for tags `v*`
(install and update with [Obtainium](https://github.com/ImranR98/Obtainium) or by downloading the APK).

Signing secrets (repository → Settings → Secrets and variables → Actions):
`KS_KEYSTORE_BASE64`, `KS_STORE_PASSWORD`, `KS_KEY_PASSWORD`, `KS_KEY_ALIAS`.
Without them the APK is signed with a throwaway debug key. Keep the keystore safe: a different key cannot update
an installed app.

Locally: `./gradlew recordPaparazziDebug assembleRelease` (Android SDK required).

Test builds (pushes) are named after the next patch of the latest release, e.g. `0.2.1-dev.15`, so Obtainium never
mistakes them for a release; releases take the tag's version (`v0.2.0` -> `0.2.0`).

Layout snapshots: `LayoutSnapshotTest` (Paparazzi, no emulator) renders the agenda rows, the settings rows and the tab bar
on a 360 dp phone at 1x, 1.3x and 2x text and on a 411 dp phone. CI uploads them as the `layout-snapshots` artifact.
Rows switch to a stacked layout when `width / fontScale < 330 dp` (`isCompact` in `Widgets.kt`).

## Layout

```
app/src/main/java/io/github/aenariel/ksdailycompanion/
  model/   Model.kt (data), Engine.kt (rules, planning), Format.kt (leads, UTC/local)
  data/    Codec.kt (JSON, agenda import), Store.kt (state file, events fetch), Log.kt
  notify/  Scheduler.kt (alarm + receivers), Notifier.kt (notifications)
  ui/      MainActivity.kt, AgendaScreen, CharactersScreen, AlliancesScreen, KingdomsScreen, SettingsScreen, Widgets
```
