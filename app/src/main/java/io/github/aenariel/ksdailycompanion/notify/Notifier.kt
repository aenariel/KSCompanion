package io.github.aenariel.ksdailycompanion.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.aenariel.ksdailycompanion.R
import io.github.aenariel.ksdailycompanion.data.Log
import io.github.aenariel.ksdailycompanion.model.*
import io.github.aenariel.ksdailycompanion.ui.MainActivity
import java.time.ZoneId

object Notifier {
    const val CH_REMINDERS = "reminders"
    const val CH_LEGION = "legion"
    const val CH_DIGEST = "digest"
    const val CH_UPDATES = "updates"
    const val EXTRA_CHAR = "char"
    const val EXTRA_OCC = "occ"
    const val EXTRA_ITEM = "item"
    const val EXTRA_NOTIF = "notif"
    const val ACTION_PICK = "io.github.aenariel.ksdailycompanion.PICK"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REMINDERS, "Event reminders", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "Before events start (Bear Traps, legions, Castle Battle…)" })
        nm.createNotificationChannel(NotificationChannel(CH_LEGION, "Legion registration", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "Asks which legion each character is in" })
        nm.createNotificationChannel(NotificationChannel(CH_DIGEST, "Daily summary", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Today's events, once a day" })
        nm.createNotificationChannel(NotificationChannel(CH_UPDATES, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Once per new version of the app" })
    }

    fun allowed(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun builder(ctx: Context, channel: String) = NotificationCompat.Builder(ctx, channel)
        .setSmallIcon(R.drawable.ic_notify)
        .setContentIntent(openApp(ctx))
        .setAutoCancel(true)

    @SuppressLint("MissingPermission")   // checked by allowed()
    private fun show(ctx: Context, id: Int, b: NotificationCompat.Builder) {
        if (!allowed(ctx)) { Log.w("Notifications are not allowed: skipped #$id"); return }
        try { NotificationManagerCompat.from(ctx).notify(id, b.build()) } catch (e: SecurityException) { Log.e("notify #$id refused", e) }
    }

    /** A new release: tapping opens its page on GitHub. Shown once per release (see Updates). */
    fun appUpdate(ctx: Context, tag: String, url: String) {
        val open = PendingIntent.getActivity(ctx, 4343, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        Log.i("Notify app update: $tag")
        show(ctx, 4343, builder(ctx, CH_UPDATES).setContentTitle("⬆️ KSCompanion $tag is out").setContentText("Tap to open the release page.").setContentIntent(open))
    }

    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    fun post(ctx: Context, s: CompanionState, due: List<Due>, now: Long) {
        val zone = ZoneId.systemDefault()
        for (d in due) when (d) {
            is Due.Reminder -> reminder(ctx, d, now, zone, s, s.characters.firstOrNull { it.id == d.occ.charId }?.color ?: 0)
            is Due.Prompt -> prompt(ctx, d, zone, s, s.characters.firstOrNull { it.id == d.charId }?.color ?: 0)
            is Due.Digest -> digest(ctx, s, d, zone)
            is Due.Arena -> arena(ctx, d, now, zone)
            is Due.SoloPrompt -> soloPrompt(ctx, d, zone, s.characters.firstOrNull { it.id == d.charId }?.color ?: 0)
        }
    }

    private fun reminder(ctx: Context, d: Due.Reminder, now: Long, zone: ZoneId, s: CompanionState, color: Int, silent: Boolean = false) {
        val o = d.occ
        if (o.atMs < now - 5 * MIN_MS) { Log.i("Skip reminder for ${o.title}: already started"); return }
        val left = ((o.atMs - now + 30_000) / MIN_MS).toInt()
        val title = withEmoji(o.emoji, o.title) + " " + fmtIn(left)
        val text = (if (d.charNames.isEmpty()) "" else d.charNames.joinToString(", ") + " · ") + fmtBoth(o.atMs, zone)
        Log.i("Notify reminder: $title — $text (lead ${fmtLead(d.lead)})")
        val b = builder(ctx, CH_REMINDERS).setContentTitle(title).setContentText(text).setSilent(silent)
            .setWhen(o.atMs).setShowWhen(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
        if (color != 0) b.setColor(color)
        val dl = o.deadline
        if (dl == null) { show(ctx, d.id.hashCode(), b); return }
        // a deadline: one notification per closing time (a later reminder replaces it), with a "done" button per character
        val chars = d.charIds.mapNotNull { id -> s.characters.firstOrNull { it.id == id } }
        for (ch in chars.take(3)) b.addAction(0, "✓ " + when {
            chars.size == 1 -> "Done"
            chars.count { it.name == ch.name } > 1 -> "${ch.name} (${ch.alliance})"
            else -> ch.name
        }, pickIntent(ctx, ch.id, dl.occKey, DONE, deadlineNotifId(dl.occKey)))
        b.setStyle(NotificationCompat.BigTextStyle().bigText(text + if (chars.size > 3) "\nMore characters: open the app." else ""))
        show(ctx, deadlineNotifId(dl.occKey), b)
    }

    private fun deadlineNotifId(occKey: String): Int = "dl|$occKey".hashCode()

    /** After a "done" button: shows the reminder again for the characters still missing, or removes it. */
    fun refreshDeadline(ctx: Context, s: CompanionState, occKey: String) {
        val now = System.currentTimeMillis()
        val left = occurrences(s, dayOf(now) - 1, dayOf(now) + 7).filter { it.deadline?.occKey == occKey && !it.deadline.done }
        Log.i("Deadline $occKey: ${left.size} character(s) left")
        if (left.isEmpty() || left[0].atMs < now) { cancel(ctx, deadlineNotifId(occKey)); return }
        reminder(ctx, Due.Reminder("", now, 0, left[0], left.map { it.charName }, left.map { it.charId }), now, ZoneId.systemDefault(), s,
            s.characters.firstOrNull { it.id == left[0].charId }?.color ?: 0, silent = true)
    }

    /** "Swordland (Legion 2)" -> "Legion 2". */
    fun shortLabel(label: String): String = Regex("\\(([^)]*)\\)").find(label)?.groupValues?.get(1) ?: label

    private fun pickIntent(ctx: Context, charId: String, occ: String, item: String, notifId: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, "$charId|$occ|$item".hashCode(),
        Intent(ctx, PickReceiver::class.java).setAction(ACTION_PICK)
            .putExtra(EXTRA_CHAR, charId).putExtra(EXTRA_OCC, occ).putExtra(EXTRA_ITEM, item).putExtra(EXTRA_NOTIF, notifId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun prompt(ctx: Context, d: Due.Prompt, zone: ZoneId, s: CompanionState, color: Int) {
        val notifId = "p|${d.charId}|${d.occKey}".hashCode()
        val usual = d.usual?.let { u -> if (u == NONE) "not playing" else d.options.firstOrNull { it.id == u }?.let { shortLabel(it.label) } }
        val times = d.options.joinToString("\n") { o ->
            val m = parseTime(o.time)
            shortLabel(o.label) + ": " + (m?.let { fmtBoth(battleMs(s, d, o) ?: (it * MIN_MS), zone) } ?: o.time)
        }
        val title = withEmoji(d.options.first().emoji, "${shortName(s, d.group.group)}: which legion?")
        val text = "${d.charName} — registration is open." + (usual?.let { " Usual: $it." } ?: "")
        val b = builder(ctx, CH_LEGION).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n$times" + if (d.options.size > 2) "\nMore legions: open the app." else ""))
        if (color != 0) b.setColor(color)
        for (o in d.options.take(2)) b.addAction(0, shortLabel(o.label), pickIntent(ctx, d.charId, d.occKey, o.id, notifId))
        b.addAction(0, "Not playing", pickIntent(ctx, d.charId, d.occKey, NONE, notifId))
        Log.i("Notify legion question: ${d.charName} ${d.occKey}, ${d.options.size} options")
        show(ctx, notifId, b)
    }

    /** When an option's battle starts for this occurrence (first day the item's rule hits within the event). */
    private fun battleMs(s: CompanionState, d: Due.Prompt, o: TimedItem): Long? {
        val ch = s.characters.firstOrNull { it.id == d.charId } ?: return null
        val al = s.alliances[ch.alliance] ?: return null
        val v = viewFor(s, al.kingdom)
        val start = dnum(d.occKey.substringAfterLast('@')) ?: return null
        val ev = v.event(d.group.ev) ?: return null
        val m = parseTime(o.time) ?: return null
        for (n in start until start + maxOf(1, ev.len)) if (ruleHits(v, o.rule, n)) return n * DAY_MS + m * MIN_MS
        return null
    }

    private fun soloPrompt(ctx: Context, d: Due.SoloPrompt, zone: ZoneId, color: Int) {
        val notifId = "sp|${d.charId}|${d.occKey}".hashCode()
        val slots = d.event.slots.joinToString(", ") { "%02d".format(it) }
        val title = "${d.event.name} tomorrow: which time?"
        val text = "${d.charName} — tap to pick ($slots UTC)."
        val b = builder(ctx, CH_LEGION).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n" + d.event.slots.joinToString("\n") { fmtBoth((d.day * DAY_MS) + it * 60 * MIN_MS, zone) }))
        d.usual?.toIntOrNull()?.let { h -> b.addAction(0, "Usual · %02d:00 UTC".format(h), pickIntent(ctx, d.charId, d.occKey, h.toString(), notifId)) }
        b.addAction(0, "Not playing", pickIntent(ctx, d.charId, d.occKey, NONE, notifId))
        if (color != 0) b.setColor(color)
        Log.i("Notify ${d.event.name} question: ${d.charName} ${d.occKey}")
        show(ctx, notifId, b)
    }

    fun confirmPick(ctx: Context, s: CompanionState, charId: String, occ: String, item: String, notifId: Int) {
        val ch = s.characters.firstOrNull { it.id == charId } ?: return
        val group = occ.substringBeforeLast('@')
        val who = charLabel(s, ch)
        val solo = soloEvents(s).firstOrNull { it.name == group }
        val text = if (item == NONE) "$who: not playing ${shortName(s, group)}" else if (solo != null) {
            val day = dnum(occ.substringAfterLast('@'))
            val h = item.toIntOrNull() ?: 0
            "$who: $group" + (day?.let { " · ${dayLabel(it)} ${fmtBoth(it * DAY_MS + h * 60 * MIN_MS, ZoneId.systemDefault())}" } ?: "")
        } else {
            val o = s.alliances[ch.alliance]?.timed?.firstOrNull { it.id == item }
            val cg = s.choiceGroups.firstOrNull { it.group == group }
            val at = if (o != null && cg != null) battleMs(s, Due.Prompt("", 0, charId, ch.name, cg, occ, listOf(o), null), o) else null
            "$who: ${o?.label ?: item}" + (at?.let { " · ${dayLabel(dayOf(it))} ${fmtBoth(it, ZoneId.systemDefault())}" } ?: "")
        }
        show(ctx, notifId, builder(ctx, CH_LEGION).setContentTitle("Saved").setContentText(text).setSilent(true).setTimeoutAfter(15_000))
    }

    private fun arena(ctx: Context, d: Due.Arena, now: Long, zone: ZoneId) {
        val resetMs = d.resetDay * DAY_MS
        if (resetMs < now) { Log.i("Skip Arena alert for ${diso(d.resetDay)}: reset already passed"); return }
        val left = ((resetMs - now + 30_000) / MIN_MS).toInt()
        val title = "⚔️ Arena resets ${fmtIn(left)}"
        val text = "Daily reset · ${fmtBoth(resetMs, zone)}"
        Log.i("Notify Arena: $title — $text (lead ${fmtLead(d.lead)})")
        show(ctx, d.id.hashCode(), builder(ctx, CH_REMINDERS).setContentTitle(title).setContentText(text)
            .setWhen(resetMs).setShowWhen(true).setCategory(NotificationCompat.CATEGORY_REMINDER))
    }

    private fun digest(ctx: Context, s: CompanionState, d: Due.Digest, zone: ZoneId) {
        val lines = ArrayList<String>()
        val kingdoms = s.characters.filter { it.on }.mapNotNull { s.alliances[it.alliance]?.kingdom }.distinct()
        fun label(e: DayEvent) = dayEventLabel(e) + if (e.endsToday) " — " + eventStatus(e).lowercase() else ""
        for (e in globalEvents(s, d.day).sortedByDescending { it.main }) lines += (if (e.main) "Main event: " else "") + label(e)
        for (k in kingdoms) {
            val ev = kingdomEvents(s, k, d.day)
            if (ev.isEmpty()) continue
            lines += kingdomTag(k)
            for (e in ev) lines += "  " + label(e)
        }
        val occ = occurrences(s, d.day, d.day)
        val merged = LinkedHashMap<String, MutableList<String>>()
        for (o in occ) {
            val label = when (o.kind) {
                Kind.TIMED -> "${fmtBoth(o.atMs, zone)} · ${withEmoji(o.emoji, o.title)}"
                Kind.CHOICE_PENDING -> "${withEmoji(o.emoji, o.title)}: ${if (o.solo != null) "time" else "legion"} not set"
                Kind.CHOICE_NONE -> continue
                Kind.BATTLE_TBD -> "${withEmoji(o.emoji, o.title)}: time TBD"
                Kind.DEADLINE -> if (o.deadline?.done == true) continue else "${o.utcText} · ${fmtLocal(o.atMs, zone)} · ${withEmoji(o.emoji, o.title)}"
            }
            merged.getOrPut(label) { ArrayList() } += o.charName
        }
        for ((label, names) in merged) lines += "$label (${names.joinToString(", ")})"
        if (lines.isEmpty()) { Log.i("Digest for ${diso(d.day)}: nothing today"); return }
        val title = "Today in Kingshot · ${dayLabel(d.day)}"
        Log.i("Notify digest: ${lines.size} lines")
        show(ctx, d.id.hashCode(), builder(ctx, CH_DIGEST).setContentTitle(title).setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n"))))
    }

    fun test(ctx: Context) {
        val now = System.currentTimeMillis()
        show(ctx, 4242, builder(ctx, CH_REMINDERS).setContentTitle("Test notification")
            .setContentText("Notifications work · ${fmtBoth(now, ZoneId.systemDefault())}"))
        Log.i("Test notification posted (allowed=${allowed(ctx)})")
    }
}
