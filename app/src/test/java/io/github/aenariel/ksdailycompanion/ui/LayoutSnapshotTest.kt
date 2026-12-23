package io.github.aenariel.ksdailycompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.ide.common.rendering.api.SessionParams
import com.android.resources.NightMode
import io.github.aenariel.ksdailycompanion.model.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.ZoneId

/**
 * Renders the parts that break with large text, at several widths and text sizes, so they can be looked at
 * before a release (images in app/src/test/snapshots/images after `recordPaparazziDebug`; CI uploads them).
 * Sizes: a 360 dp phone at normal, 1.3x and 2x text (Android's largest), and a 411 dp phone at normal text.
 * Paparazzi scales each image down to 1000 px on its longest side, so each snapshot holds about one screen.
 */
@RunWith(Parameterized::class)
class LayoutSnapshotTest(private val label: String, private val device: DeviceConfig) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun sizes(): List<Array<Any>> = listOf(
            arrayOf("360dp-1.0x", DeviceConfig.NEXUS_5.copy(fontScale = 1.0f, nightMode = NightMode.NIGHT)),
            arrayOf("360dp-1.3x", DeviceConfig.NEXUS_5.copy(fontScale = 1.3f, nightMode = NightMode.NIGHT)),
            arrayOf("360dp-2.0x", DeviceConfig.NEXUS_5.copy(fontScale = 2.0f, nightMode = NightMode.NIGHT)),
            arrayOf("411dp-1.0x", DeviceConfig.PIXEL_5.copy(fontScale = 1.0f, nightMode = NightMode.NIGHT)),
        )
    }

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = device,
        theme = "android:Theme.Material.NoActionBar",
        renderingMode = SessionParams.RenderingMode.V_SCROLL,   // full width, as tall as the content
        showSystemUi = false,
    )

    private val shared = Shared(
        "2026-11-09",
        listOf(
            CycleEvent("armament2", "🛡️", "Armament Competition", 4, 2, 14),
            CycleEvent("mobilization", "🏆", "Alliance Mobilization", 14, 7, 28, main = true),
            CycleEvent("triclash", "🏤", "Tri-Alliance Clash", 14, 6, 28, short = "Tri-Alliance"),
            CycleEvent("kvkmatch", "🌟 🏰", "KvK: Matchmaking Phase", 19, 2, 28, lastDay = false, highlight = true),
        ),
        emptyList(),
        deadlines = listOf(Deadline("tri-vote", "triclash", "voting ends", 5, "24 UTC"), Deadline("tri-reg", "triclash", "registration ends", 5, "23 UTC")),
    )

    /** Two kingdoms, three alliances, four characters (one with a long name), Friday 27/11 and Saturday 28/11 2026. */
    private val state: CompanionState = freshState(shared, 1).let { s ->
        s.copy(
            kingdoms = mapOf("1130" to defaultKingdom("old"), "2116" to defaultKingdom("young")),
            alliances = mapOf("Ffs" to defaultAlliance("1130"), "VAR" to defaultAlliance("2116"), "TKO" to defaultAlliance("2116")),
            characters = listOf(
                Character("a", "Pingu", "Ffs", color = PALETTE[1]),
                Character("b", "Pingu", "VAR", color = PALETTE[6]),
                Character("c", "GinSoakedLady", "TKO", color = PALETTE[2]),
                Character("d", "Mara", "VAR", color = PALETTE[4]),
            ),
            notes = listOf(
                DayNote("n1", dnum("2026-11-28")!!, 30, "Castle cargo run, bring the long-range marches home first"),
                DayNote("n2", dnum("2026-11-28")!!, 10 * 60, "Shield up", "c", listOf(15, 60)),
            ),
        )
    }
    private val fri = dnum("2026-11-27")!!
    private val now = fri * DAY_MS + 5 * 60 * MIN_MS

    @Composable
    private fun Screen(content: @Composable () -> Unit) {
        KsTheme(Accent.BLUE) {
            androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(horizontal = 12.dp)) { content() }
            }
        }
    }

    private val byId get() = state.characters.associateBy { it.id }
    private val zone = ZoneId.of("Europe/Lisbon")

    @Composable
    private fun Events(n: Int) {
        GlobalRows(globalEvents(state, n))
        for (k in listOf("1130", "2116")) {
            val ev = kingdomEvents(state, k, n)
            if (ev.isEmpty()) continue
            GroupLabel("🏰 " + kingdomTag(k))
            for (e in ev) EventRow(e)
        }
    }

    @Composable
    private fun Scheduled(n: Int) {
        GroupLabel("🕒 Scheduled")
        for ((o, chars) in mergeRows(occurrences(state, n, n), byId)) OccurrenceRow(o, chars, now, zone) {}
    }

    @Test
    fun agendaEvents() {
        paparazzi.snapshot {
            Screen {
                ScreenHeader(Tab.AGENDA, hint = "Game days are UTC days. Times: UTC · your local time (Europe/Lisbon).")
                AgendaViews(false) {}
                SectionCard(dayLabel(fri)) { Events(fri) }
            }
        }
    }

    @Test
    fun daysUntil() {
        paparazzi.snapshot { Screen { AgendaViews(true) {}; DaysUntil(upcoming(state, fri), fri) } }
    }

    @Test
    fun agendaDeadlines() {
        val rows = occurrences(withDeadline(state, "a", occKey("tri-vote", fri - 4), true), fri, fri).filter { it.kind == Kind.DEADLINE && it.charId in setOf("a", "c") }
        paparazzi.snapshot { Screen { SectionCard(dayLabel(fri)) { for ((o, chars) in mergeRows(rows, byId)) OccurrenceRow(o, chars, now, zone) {} } } }
    }

    @Test
    fun agendaScheduledFriday() {
        paparazzi.snapshot { Screen { SectionCard(dayLabel(fri)) { Scheduled(fri) } } }
    }

    @Test
    fun agendaScheduledSaturday() {
        paparazzi.snapshot { Screen { SectionCard(dayLabel(fri + 1), trailing = { AddNoteButton {} }) { Scheduled(fri + 1) } } }
    }

    @Test
    fun trialsAndTabs() {
        paparazzi.snapshot {
            Screen {
                SectionCard(dayLabel(fri)) { GroupLabel("🔮 Mystic Trials"); TrialsTable(trialsOn(state, fri)) }
                Spacer(Modifier.height(12.dp))
                AppNavBar(Tab.AGENDA) {}
                Spacer(Modifier.height(12.dp))
                AppNavBar(Tab.CHARACTERS) {}
            }
        }
    }

    @Test
    fun settingsRows() {
        paparazzi.snapshot {
            Screen {
                ScreenHeader(Tab.SETTINGS)
                SectionCard("Reminders") {
                    ValueRow("Default: before each event", "12h, 2h") {}
                    ValueRow("🏯 Swordland", "default") {}
                    ValueRow("🌟 🏰 KvK Castle Battle", "default") {}
                }
                SectionCard("Questions") {
                    ValueRow("Ask which legion at", "12:00 UTC · 12:00 local", "On registration days, for each character without a pick for that week.") {}
                    ValueRow("Ask the Eternity's Reach time at", "12:00 UTC · 12:00 local", "The day before, for each character without a time.") {}
                }
            }
        }
    }

    @Test
    fun settingsArena() {
        paparazzi.snapshot {
            Screen {
                SectionCard("Arena") {
                    SwitchRow("Remind me before the daily reset", true, "Arena attempts reset at 00:00 UTC") {}
                    ValueRow("Before the reset", "15m", "23:45 UTC · 23:45 local") {}
                }
                SectionCard("Help") {
                    ValueRow("Something wrong? Send the log to Pingu 🐧", "Send log",
                        "Opens the share menu: pick your chat with Pingu (Telegram, Discord…). Only the app's technical log is sent.") {}
                }
                CharDots(state.characters, suffix = "legion not set")
            }
        }
    }

    @Test
    fun updates() {
        val info = io.github.aenariel.ksdailycompanion.data.Updates.Info(true, "0.3.1-dev.28", "v0.3.2",
            "https://github.com/aenariel/KSCompanion/releases/tag/v0.3.2", dnum("2026-12-03")!! * DAY_MS + 13 * 3_600_000L, "")
        paparazzi.snapshot {
            Screen {
                UpdateAvailableCard(info, {}, {})
                AppUpdatesCard(info, {}, {}, {}, key = null)
                SectionCard("Notifications on this phone") {
                    ButtonRow {
                        androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("Notification settings") }
                        androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("Send a test") }
                    }
                    ButtonRow {
                        androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("Autostart") }
                        androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("Battery") }
                        androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("App info") }
                    }
                }
            }
        }
    }
}
