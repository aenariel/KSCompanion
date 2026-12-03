package io.github.aenariel.ksdailycompanion.data

import android.content.Context
import io.github.aenariel.ksdailycompanion.model.*
import io.github.aenariel.ksdailycompanion.notify.Notifier
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * App update check against the latest GitHub release, at most once a day while the switch is on.
 * The notification and the Agenda card show once per release (the card until dismissed); Settings always shows
 * the latest release while the switch is on. Kept in its own preferences: phone settings, not part of backups.
 */
object Updates {
    private const val API = "https://api.github.com/repos/aenariel/KSCompanion/releases/latest"
    private const val RELEASES = "https://github.com/aenariel/KSCompanion/releases"
    private const val PREFS = "updates"
    private const val EVERY_MS = 24 * 3_600_000L

    data class Info(
        val on: Boolean, val installed: String, val latest: String, val url: String, val checkedAt: Long, val dismissed: String,
    ) {
        val newer: Boolean get() = latest.isNotBlank() && isNewerRelease(latest, installed)
        val showCard: Boolean get() = on && newer && dismissed != latest
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, 0)

    fun installed(ctx: Context): String =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    fun info(ctx: Context): Info = prefs(ctx).let { p ->
        Info(p.getBoolean("on", true), installed(ctx), p.getString("latest", "") ?: "", p.getString("url", "") ?: "",
            p.getLong("checkedAt", 0L), p.getString("dismissed", "") ?: "")
    }

    fun setOn(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("on", on).apply(); Log.i("Update check ${if (on) "on" else "off"}") }

    fun dismiss(ctx: Context, tag: String) { prefs(ctx).edit().putString("dismissed", tag).apply(); Log.i("Update card dismissed for $tag") }

    /** Blocking: call off the main thread. [force] skips the daily limit (Check now). Returns a message, or null when skipped. */
    fun check(ctx: Context, reason: String, force: Boolean = false): String? {
        val p = prefs(ctx)
        if (!p.getBoolean("on", true)) return null
        val now = System.currentTimeMillis()
        val last = p.getLong("checkedAt", 0L)
        if (!force && now - last < EVERY_MS) return null
        val t0 = now
        Log.i("Update check ($reason): installed ${installed(ctx)}, last check ${if (last == 0L) "never" else fmtUtc(last) + " " + dayLabel(dayOf(last))}")
        return try {
            val c = URL(API).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 10_000; c.useCaches = false
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "KSCompanion")
            val code = c.responseCode
            if (code != 200) { Log.w("Update check: HTTP $code"); return "Could not check for updates (HTTP $code)" }
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = o.optString("tag_name").trim()
            // Only links to this repository's releases are opened; anything else falls back to the releases page
            val url = o.optString("html_url").takeIf { it.startsWith("$RELEASES/") } ?: RELEASES
            if (tag.isBlank()) { Log.w("Update check: no tag in the answer"); return "Could not check for updates" }
            p.edit().putString("latest", tag).putString("url", url).putLong("checkedAt", now).apply()
            val inst = installed(ctx)
            val newer = isNewerRelease(tag, inst)
            Log.i("Update check: latest $tag, installed $inst, ${if (newer) "newer" else "not newer"} (${System.currentTimeMillis() - t0} ms)")
            if (newer && p.getString("notified", "") != tag) {
                Notifier.appUpdate(ctx, tag, url)
                p.edit().putString("notified", tag).apply()
            }
            if (newer) "KSCompanion $tag is available" else "KSCompanion is up to date ($tag)"
        } catch (e: Exception) {
            Log.w("Update check failed: ${e.javaClass.simpleName}: ${e.message}")
            "Could not check for updates (offline?)"
        }
    }
}
