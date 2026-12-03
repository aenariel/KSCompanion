package io.github.aenariel.ksdailycompanion.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import io.github.aenariel.ksdailycompanion.data.Updates
import io.github.aenariel.ksdailycompanion.model.*

/** Agenda: a new release, shown until dismissed (once per release). */
@Composable
fun UpdateAvailableCard(info: Updates.Info, onOpen: () -> Unit, onDismiss: () -> Unit) {
    SectionCard("⬆️ Update available") {
        Text("KSCompanion ${info.latest} is out. You have v${info.installed}.")
        Row {
            TextButton(onClick = onOpen) { Text("Open release") }
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

/** Settings: the switch and, while it is on, always the latest release and its link. */
@Composable
fun AppUpdatesCard(info: Updates.Info, onToggle: (Boolean) -> Unit, onOpen: () -> Unit, onCheck: () -> Unit, key: String? = "set-updates") {
    SectionCard("⬆️ App updates", key = key) {
        SwitchRow("Check for app updates", info.on, "Once a day, from the GitHub releases. You get one notification per new version.") { onToggle(it) }
        if (info.on) {
            val checked = if (info.checkedAt > 0) "Checked ${dayLabel(dayOf(info.checkedAt))} ${fmtUtc(info.checkedAt)}" else "Not checked yet"
            ValueRow("Latest release", info.latest.ifBlank { "unknown" } + if (info.newer) " (new)" else "",
                "Installed: v${info.installed} · $checked") { if (info.url.isNotBlank()) onOpen() }
            Row {
                if (info.url.isNotBlank()) TextButton(onClick = onOpen) { Text("Open release page") }
                TextButton(onClick = onCheck) { Text("Check now") }
            }
        }
    }
}
