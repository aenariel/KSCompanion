package io.github.aenariel.ksdailycompanion.model

import java.time.LocalDate
import kotlin.math.max

// Date math and rules ported from KSDailyAgenda (dnum, diso, wday, cycleHit, specialHit, ruleHits, hourOf).
// Days are UTC day numbers (days since 1970-01-01), as in the agenda.

const val DAY_MS = 86_400_000L
const val MIN_MS = 60_000L

fun dnum(iso: String): Int? = try { LocalDate.parse(iso.trim()).toEpochDay().toInt() } catch (e: Exception) { null }
fun diso(n: Int): String = LocalDate.ofEpochDay(n.toLong()).toString()
/** 0 = Monday. */
fun wday(n: Int): Int = mod(n + 3, 7)
fun mod(a: Int, b: Int): Int = ((a % b) + b) % b
fun dayOf(ms: Long): Int = Math.floorDiv(ms, DAY_MS).toInt()

/** "20 UTC", "20:30 UTC", "7" -> minutes after 00:00 UTC; null when there is no hour. */
fun parseTime(t: String): Int? {
    val m = Regex("(\\d{1,2})(?::(\\d{2}))?").find(t) ?: return null
    val h = m.groupValues[1].toInt()
    val mm = m.groupValues[2].ifEmpty { "0" }.toInt()
    if (h > 24 || mm > 59) return null
    return h * 60 + mm
}

fun timeString(min: Int): String = "%02d:%02d UTC".format(min / 60, min % 60)

/** Order of the agenda's default event list, used to sort events for display. */
val ORDER = listOf(
    "brawl", "merchant", "swordland", "championship", "armament1", "fishing", "sanctuary", "desert", "officer1", "armament2",
    "divination", "officer2", "hallheroes", "sg", "glaives", "vikings", "eternity", "roulette", "beasts", "brew", "allout",
    "castle", "cesares", "mobilization", "triclash", "kvkmatch", "kvkprep", "kvkbattle",
)

private fun orderOf(id: String): Int = ORDER.indexOf(id).let { if (it < 0) 999 else it }

/** Shared events plus one kingdom's own events (the agenda's makeView). */
class View(anchor: String, cycle: List<CycleEvent>, val special: List<SpecialEvent>) {
    val anchorN: Int = dnum(anchor) ?: 0
    val cycle: List<CycleEvent> = cycle.sortedBy { orderOf(it.id) }
    fun event(id: String): CycleEvent? = cycle.firstOrNull { it.id == id }
}

fun viewFor(state: CompanionState, kingdomName: String): View {
    val k = state.kingdoms[kingdomName] ?: Kingdom()
    val ids = state.shared.cycle.map { it.id }.toSet()
    return View(state.shared.anchor, state.shared.cycle + k.cycle.filter { it.id !in ids }, state.shared.special + k.special)
}

data class Hit(val start: Int, val end: Int, val dayIdx: Int)

fun cycleHit(v: View, ev: CycleEvent, n: Int): Hit? {
    if (!ev.hasStart) return null
    val every = max(1, ev.every)
    val len = max(1, ev.len)
    val off = mod(n - v.anchorN - ev.start, every)
    return if (off < len) Hit(n - off, n - off + len - 1, off + 1) else null
}

fun specialHit(sp: SpecialEvent, n: Int): Hit? {
    val s = dnum(sp.from) ?: return null
    val e = (if (sp.to.isBlank()) null else dnum(sp.to)) ?: s
    return if (n in s..e) Hit(s, e, n - s + 1) else null
}

fun ruleHits(v: View, rule: Rule, n: Int): Boolean = when (rule.type) {
    "every" -> dnum(rule.date)?.let { mod(n - it, max(1, rule.every)) == 0 } ?: false
    "date" -> dnum(rule.date) == n
    "weekday" -> wday(n) in rule.days
    "event" -> {
        val ev = v.event(rule.ev)
        val h = ev?.let { cycleHit(v, it, n) }
        if (h == null) false else {
            val from = if (rule.from != 0) rule.from else 1
            val to = if (rule.to != 0) rule.to else from
            val blocked = rule.unless.isNotBlank() && v.event(rule.unless)?.let { cycleHit(v, it, n) } != null
            !blocked && h.dayIdx in from..to
        }
    }
    else -> false
}

// ---------------------------------------------------------------- planning

enum class Kind { TIMED, CHOICE_PENDING, CHOICE_NONE, BATTLE_TBD, DEADLINE }

data class ChoiceInfo(val group: ChoiceGroup, val occKey: String, val options: List<TimedItem>, val selected: String?, val explicit: Boolean)

/** Eternity's Reach and the like: a time slot picked per character and occurrence (hour as text, or NONE). */
data class SoloInfo(val event: SoloEvent, val occKey: String, val selected: String?, val explicit: Boolean)

/** A vote or registration to close: [done] when the character ticked it, or ([viaPick]) already chose a legion that week. */
data class DeadlineInfo(val occKey: String, val done: Boolean, val viaPick: Boolean)

data class Occurrence(
    val charId: String,
    /** Name with alliance and kingdom, e.g. "Pingu (Ffs, #1130)". */
    val charName: String,
    /** Key for reminder leads: "t:<itemId>", "grp:<group>" (grouped items), "c:<eventId>", "g:<legion group>". */
    val key: String,
    val emoji: String,
    val title: String,
    val day: Int,
    /** Minutes after 00:00 UTC, null for day-only rows (a legion not picked yet). */
    val minute: Int?,
    val kind: Kind = Kind.TIMED,
    val choice: ChoiceInfo? = null,
    /** The character's alliance (used by the Sanctuary/Fortress hours, which are per alliance). */
    val alliance: String = "",
    val solo: SoloInfo? = null,
    /** KvK, Castle Battle… */
    val highlight: Boolean = false,
    /** Character name alone, e.g. "Pingu". */
    val who: String = "",
    /** Alliance and kingdom, e.g. "Ffs, #1130". */
    val where: String = "",
    /** A one-off reminder ([DayNote]): its id, and its own lead times. */
    val noteId: String? = null,
    val noteLeads: List<Int>? = null,
    val deadline: DeadlineInfo? = null,
) {
    /** The UTC hour; the end of the day reads "24:00 UTC", so it isn't taken for the day's first minute. */
    val utcText: String get() = if (minute == 1440) timeString(1440) else fmtUtc(atMs)
    val atMs: Long get() = day * DAY_MS + (minute ?: 0) * MIN_MS
}

fun occKey(group: String, startDay: Int): String = "$group@${diso(startDay)}"

/** "1130" -> "#1130"; names that are not a number stay as they are. */
fun kingdomTag(name: String): String = if (name.isNotEmpty() && name.all { it.isDigit() }) "#$name" else name

/** "Ffs, #1130": the same format everywhere (characters, alliances, agenda rows). */
fun allianceLabel(tag: String, kingdom: String?): String = if (kingdom.isNullOrBlank()) tag else "$tag, ${kingdomTag(kingdom)}"

/** "Pingu (Ffs, #1130)": tells apart characters with the same name. */
fun charLabel(state: CompanionState, ch: Character): String =
    "${ch.name} (${allianceLabel(ch.alliance, state.alliances[ch.alliance]?.kingdom)})"

/** The published short name of the event called [name]: "Swordland Showdown" -> "Swordland". */
fun shortName(s: CompanionState, name: String): String = s.shared.cycle.firstOrNull { it.name == name }?.shortOrName ?: name

/** Title of an alliance time: "Trap 1", "Swordland (Legion 1)", "Vikings" (the day only shows in the alliance settings). */
/** A time on a single date (rule "date") whose day is before [today]: it won't happen again. */
fun isPastOneOff(t: TimedItem, today: Int): Boolean = t.rule.type == "date" && (dnum(t.rule.date) ?: Int.MAX_VALUE) < today

fun itemTitle(s: CompanionState, t: TimedItem): String = if (t.group == VIKING_GROUP) shortName(s, t.group) else t.label

/** Cycle offset so that an event of period [every] starts on [date]. */
fun startFromDate(v: View, date: Int, every: Int): Int = mod(date - v.anchorN, max(1, every))

/** The current run of an event if it is on, else the next one. Callers check [CycleEvent.hasStart] first. */
fun currentOrNext(v: View, ev: CycleEvent, n: Int): Hit {
    require(ev.hasStart) { "${ev.id} has no start date" }
    cycleHit(v, ev, n)?.let { return it }
    val every = max(1, ev.every)
    val s = n + (every - mod(n - v.anchorN - ev.start, every))
    return Hit(s, s + max(1, ev.len) - 1, 0)
}

/** The start of [ev] when its period becomes [every]: the current (or next) run on day [n] stays where it is. */
fun startWithPeriod(anchor: String, ev: CycleEvent, every: Int, n: Int): Int {
    if (!ev.hasStart) return NO_START
    if (ev.every == every) return mod(ev.start, max(1, every))
    val v = View(anchor, emptyList(), emptyList())
    return startFromDate(v, currentOrNext(v, ev, n).start, every)
}

/** Everything with a date for the characters that are on, days [fromDay, toDay], sorted by time. */
fun occurrences(state: CompanionState, fromDay: Int, toDay: Int): List<Occurrence> {
    val out = ArrayList<Occurrence>()
    val choiceNames = state.choiceGroups.map { it.group }.toSet()
    for (ch in state.characters) {
        if (!ch.on) continue
        val al = state.alliances[ch.alliance] ?: continue
        val v = viewFor(state, al.kingdom)
        val label = charLabel(state, ch)
        val where = allianceLabel(ch.alliance, al.kingdom)
        fun occ(key: String, emoji: String, title: String, n: Int, minute: Int?, kind: Kind = Kind.TIMED, choice: ChoiceInfo? = null,
                solo: SoloInfo? = null, highlight: Boolean = false) =
            Occurrence(ch.id, label, key, emoji, title, n, minute, kind, choice, ch.alliance, solo, highlight, ch.name, where)
        for (n in fromDay..toDay) {
            for (it in al.timed) {
                if (!it.on || it.group in choiceNames || "t:${it.id}" in ch.off) continue
                if (!ruleHits(v, it.rule, n)) continue
                val m = parseTime(it.time) ?: continue
                out += occ(if (it.group.isNotBlank()) groupKey(it.group) else "t:${it.id}", it.emoji, itemTitle(state, it), n, m)
            }
            for (cg in state.choiceGroups) {
                if ("g:${cg.group}" in ch.off) continue
                val items = al.timed.filter { it.on && it.group == cg.group }
                val hits = items.filter { ruleHits(v, it.rule, n) }
                if (hits.isEmpty()) continue
                val start = v.event(cg.ev)?.let { cycleHit(v, it, n) }?.start ?: n
                val key = occKey(cg.group, start)
                val explicit = state.picks[ch.id]?.get(key)
                val sel = explicit ?: ch.usual[cg.group]
                val info = ChoiceInfo(cg, key, items, sel, explicit != null)
                val emoji = items.first().emoji
                when {
                    sel == null -> out += occ("g:${cg.group}", emoji, shortName(state, cg.group), n, null, Kind.CHOICE_PENDING, info)
                    sel == NONE -> out += occ("g:${cg.group}", emoji, shortName(state, cg.group), n, null, Kind.CHOICE_NONE, info)
                    else -> {
                        val it = hits.firstOrNull { x -> x.id == sel } ?: continue
                        val m = parseTime(it.time) ?: continue
                        out += occ("g:${cg.group}", it.emoji, itemTitle(state, it), n, m, Kind.TIMED, info)
                    }
                }
            }
            for (ev in v.cycle) {
                if (!ev.on || ev.startTime.isBlank() || "c:${ev.id}" in ch.off) continue
                val h = cycleHit(v, ev, n) ?: continue
                if (h.start != n) continue
                val m = parseTime(ev.startTime) ?: continue
                out += occ("c:${ev.id}", evEmoji(ev), ev.shortOrName, n, m, highlight = ev.highlight)
            }
            for (dl in state.shared.deadlines.orEmpty()) {
                val ev = v.event(dl.ev) ?: continue
                val h = cycleHit(v, ev, n) ?: continue
                val m = parseTime(dl.time) ?: continue
                if (h.dayIdx != dl.day || !hasDeadline(state, ch, dl)) continue
                val picks = state.picks[ch.id].orEmpty()
                val group = state.choiceGroups.firstOrNull { it.ev == dl.ev }?.group
                val picked = group != null && occKey(group, h.start) in picks
                val key = occKey(dl.id, h.start)
                out += occ(dl.key, ev.emoji, deadlineTitle(ev, dl), n, m, Kind.DEADLINE)
                    .copy(deadline = DeadlineInfo(key, picked || picks[key] == DONE, picked))
            }
            for (se in soloEvents(state)) {
                if (se.key in ch.off) continue
                val ev = v.event(se.id) ?: continue
                if (!ev.on) continue
                val h = cycleHit(v, ev, n) ?: continue
                val key = occKey(se.name, h.start)
                val explicit = state.picks[ch.id]?.get(key)
                val sel = explicit ?: ch.usual[se.name]
                val info = SoloInfo(se, key, sel, explicit != null)
                val hour = sel?.toIntOrNull()
                out += when {
                    sel == null -> occ(se.key, ev.emoji, se.name, n, null, Kind.CHOICE_PENDING, solo = info)
                    sel == NONE || hour == null -> occ(se.key, ev.emoji, se.name, n, null, Kind.CHOICE_NONE, solo = info)
                    else -> occ(se.key, ev.emoji, se.name, n, hour * 60, solo = info)
                }
            }
            if (isBattleDay(n) && BATTLE_KEY !in ch.off) {
                val hours = state.battles[ch.alliance]?.get(diso(n)).orEmpty()
                if (hours.isEmpty()) out += occ(BATTLE_KEY, BATTLE_EMOJI, BATTLE_TITLE, n, null, Kind.BATTLE_TBD)
                for (hr in hours.sorted()) out += occ(BATTLE_KEY, BATTLE_EMOJI, BATTLE_TITLE, n, hr * 60)
            }
        }
    }
    out += noteOccurrences(state, fromDay, toDay)
    return sortOccurrences(out)
}

fun deadlineTitle(ev: CycleEvent, dl: Deadline): String = "${ev.shortOrName}: ${dl.label}"

/** False when the character has it off, or doesn't play that event (group off, or usually "not playing"). */
fun hasDeadline(state: CompanionState, ch: Character, dl: Deadline): Boolean {
    if (dl.key in ch.off) return false
    val group = state.choiceGroups.firstOrNull { it.ev == dl.ev }?.group ?: return true
    return "g:$group" !in ch.off && ch.usual[group] != NONE
}

/** Ticks (or unticks) a deadline for a character. */
fun withDeadline(s: CompanionState, charId: String, occKey: String, done: Boolean): CompanionState {
    val mine = s.picks[charId].orEmpty()
    return s.copy(picks = s.picks + (charId to if (done) mine + (occKey to DONE) else mine - occKey))
}

fun sortOccurrences(list: List<Occurrence>): List<Occurrence> =
    list.sortedWith(compareBy<Occurrence>({ it.day }, { it.minute ?: -1 }, { it.title }, { it.charName }))

/** One-off reminders ([DayNote]) as rows: shown even with no character, or with a character that is off. */
fun noteOccurrences(state: CompanionState, fromDay: Int, toDay: Int): List<Occurrence> {
    val byId = state.characters.associateBy { it.id }
    return state.notes.filter { it.day in fromDay..toDay }.map { nt ->
        val ch = nt.charId?.let { byId[it] }
        val al = ch?.let { state.alliances[it.alliance] }
        Occurrence(ch?.id ?: "", ch?.let { charLabel(state, it) } ?: "", "n:${nt.id}", NOTE_EMOJI, nt.text, nt.day, nt.minute,
            alliance = ch?.alliance ?: "", who = ch?.name ?: "", where = ch?.let { allianceLabel(it.alliance, al?.kingdom) } ?: "",
            noteId = nt.id, noteLeads = nt.leads)
    }
}

const val NOTE_EMOJI = "📌"

/** Something to notify about. Characters in the same alliance or kingdom share one reminder for the same thing. */
sealed class Due {
    abstract val id: String
    abstract val fireAt: Long

    data class Reminder(override val id: String, override val fireAt: Long, val lead: Int, val occ: Occurrence, val charNames: List<String>,
                        val charIds: List<String> = emptyList()) : Due()
    data class Prompt(override val id: String, override val fireAt: Long, val charId: String, val charName: String,
                      val group: ChoiceGroup, val occKey: String, val options: List<TimedItem>, val usual: String?) : Due()
    data class Digest(override val id: String, override val fireAt: Long, val day: Int) : Due()
    /** Arena: a few minutes before the daily reset at 00:00 UTC that starts [resetDay]. */
    data class Arena(override val id: String, override val fireAt: Long, val resetDay: Int, val lead: Int) : Due()
    /** Asks the day before which slot a character will play (Eternity's Reach). */
    data class SoloPrompt(override val id: String, override val fireAt: Long, val charId: String, val charName: String,
                          val event: SoloEvent, val occKey: String, val day: Int, val usual: String?) : Due()
}

/** Votes and registrations: 2 h before unless set otherwise. */
val DEADLINE_LEADS = listOf(120)
fun defaultLeadsFor(s: Settings, key: String): List<Int> = if (key.startsWith("dl:")) DEADLINE_LEADS else s.defaultLeads
fun leadsFor(s: Settings, key: String): List<Int> = s.leads[key] ?: defaultLeadsFor(s, key)

/** All notifications whose time falls in (afterMs, uptoMs]. */
fun dueBetween(state: CompanionState, afterMs: Long, uptoMs: Long): List<Due> {
    val s = state.settings
    val maxLead = (s.defaultLeads + s.leads.values.flatten() + state.notes.flatMap { it.leads }).maxOrNull() ?: 0
    val fromDay = dayOf(afterMs) - 1
    val toDay = dayOf(uptoMs) + 1 + (maxLead + 1439) / 1440
    val out = ArrayList<Due>()

    val merged = LinkedHashMap<String, Due.Reminder>()
    for (o in occurrences(state, fromDay, toDay)) {
        if (o.kind != Kind.TIMED && (o.kind != Kind.DEADLINE || o.deadline?.done == true)) continue
        for (lead in o.noteLeads ?: leadsFor(s, o.key)) {
            val fire = o.atMs - lead * MIN_MS
            if (fire <= afterMs || fire > uptoMs) continue
            val id = "r|${o.key}|${o.atMs}|$lead"
            val prev = merged[id]
            merged[id] = if (prev == null) Due.Reminder(id, fire, lead, o, listOfNotNull(o.charName.ifBlank { null }), listOf(o.charId))
            else prev.copy(charNames = (prev.charNames + o.charName).distinct(), charIds = prev.charIds + o.charId)
        }
    }
    out += merged.values

    for (ch in state.characters) {
        if (!ch.on) continue
        val al = state.alliances[ch.alliance] ?: continue
        val v = viewFor(state, al.kingdom)
        for (cg in state.choiceGroups) {
            if ("g:${cg.group}" in ch.off) continue
            val items = al.timed.filter { it.on && it.group == cg.group }
            if (items.isEmpty()) continue
            val ev = v.event(cg.ev) ?: continue
            for (n in fromDay..toDay) {
                val h = cycleHit(v, ev, n) ?: continue
                if (h.dayIdx !in cg.regFrom..cg.regTo) continue
                val key = occKey(cg.group, h.start)
                if (state.picks[ch.id]?.containsKey(key) == true) continue
                val fire = n * DAY_MS + s.promptMin * MIN_MS
                if (fire <= afterMs || fire > uptoMs) continue
                out += Due.Prompt("p|${ch.id}|$key|$n", fire, ch.id, charLabel(state, ch), cg, key, items, ch.usual[cg.group])
            }
        }
    }

    for (ch in state.characters) {
        if (!ch.on) continue
        val al = state.alliances[ch.alliance] ?: continue
        val v = viewFor(state, al.kingdom)
        for (se in soloEvents(state)) {
            if (se.key in ch.off) continue
            val ev = v.event(se.id) ?: continue
            if (!ev.on) continue
            for (n in fromDay..toDay) {
                val h = cycleHit(v, ev, n) ?: continue
                if (h.start != n) continue
                val key = occKey(se.name, h.start)
                if (state.picks[ch.id]?.containsKey(key) == true) continue
                val fire = (n - 1) * DAY_MS + s.soloPromptMin * MIN_MS
                if (fire <= afterMs || fire > uptoMs) continue
                out += Due.SoloPrompt("sp|${ch.id}|$key", fire, ch.id, charLabel(state, ch), se, key, n, ch.usual[se.name])
            }
        }
    }

    if (s.arenaOn && state.characters.any { it.on }) {
        for (n in fromDay..toDay) {
            val fire = n * DAY_MS - s.arenaLead * MIN_MS
            if (fire <= afterMs || fire > uptoMs) continue
            out += Due.Arena("a|$n", fire, n, s.arenaLead)
        }
    }

    if (s.digestOn && state.characters.any { it.on }) {
        for (n in fromDay..toDay) {
            val fire = n * DAY_MS + s.digestMin * MIN_MS
            if (fire <= afterMs || fire > uptoMs) continue
            out += Due.Digest("d|$n", fire, n)
        }
    }
    return out.sortedBy { it.fireAt }
}

/** The earliest notification after [afterMs], looking [horizonDays] ahead. */
fun nextFire(state: CompanionState, afterMs: Long, horizonDays: Int = 8): Long? =
    dueBetween(state, afterMs, afterMs + horizonDays * DAY_MS).firstOrNull()?.fireAt

// ---------------------------------------------------------------- day view

data class DayEvent(
    val key: String, val emoji: String, val name: String, val dayIdx: Int, val len: Int, val showDay: Boolean, val maxDay: Int,
    /** Last day of a multi-day event (unless the event turns that off). */
    val endsToday: Boolean = false,
    val endTime: String = "",
    val highlight: Boolean = false,
    /** The week's main event. */
    val main: Boolean = false,
) {
    val oneDay: Boolean get() = len == 1
}

/** Events running on day n in one kingdom (the agenda's eventsFor, without the "tomorrow" rows). */
fun dayEvents(v: View, n: Int): List<DayEvent> {
    val list = ArrayList<DayEvent>()
    for (ev in v.cycle) {
        if (!ev.on) continue
        val h = cycleHit(v, ev, n) ?: continue
        if (ev.days.isNotEmpty() && h.dayIdx !in ev.days) continue
        list += DayEvent("c:${ev.id}", evEmoji(ev), ev.name, h.dayIdx, h.end - h.start + 1, ev.showDay, ev.maxDay,
            ev.lastDay && h.end == n && h.end > h.start, ev.endTime, ev.highlight, ev.main)
    }
    for (sp in v.special) {
        if (!sp.on) continue
        val h = specialHit(sp, n) ?: continue
        list += DayEvent("s:${sp.id}", sp.emoji, sp.name, h.dayIdx, h.end - h.start + 1, sp.showDay, 0, h.end == n && h.end > h.start)
    }
    val seen = HashSet<String>()
    return list.filter { seen.add(it.name) }
}

fun dayEventLabel(e: DayEvent): String {
    val d = if (e.maxDay > 0) minOf(e.dayIdx, e.maxDay) else e.dayIdx
    val tail = if (e.len > 1) " (day $d/${e.len})" else ""
    return withEmoji(e.emoji, e.name + tail)
}

/** Events the same in every kingdom (events.json) on day n. */
fun globalEvents(state: CompanionState, n: Int): List<DayEvent> =
    dayEvents(View(state.shared.anchor, state.shared.cycle, state.shared.special), n)

/** A kingdom's own events on day n. */
fun kingdomEvents(state: CompanionState, kingdom: String, n: Int): List<DayEvent> {
    val k = state.kingdoms[kingdom] ?: return emptyList()
    val ids = state.shared.cycle.map { it.id }.toSet()
    return dayEvents(View(state.shared.anchor, k.cycle.filter { it.id !in ids }, k.special), n)
}

/** Left column of an event row: "Last day", "Today only" or "day 3/7". */
fun eventStatus(e: DayEvent): String = when {
    e.endsToday -> "Last day"
    e.oneDay -> "Today only"
    else -> "day ${if (e.maxDay > 0) minOf(e.dayIdx, e.maxDay) else e.dayIdx}/${e.len}"
}

/** "ends 12:00 UTC" under "Last day" when the event ends at a set hour. */
fun eventEndNote(e: DayEvent): String? = if (e.endsToday) parseTime(e.endTime)?.let { "ends " + timeString(it) } else null

/** Last day or a one-day event: shown with the accent. */
fun eventMarked(e: DayEvent): Boolean = e.endsToday || e.oneDay

// ---------------------------------------------------------------- days until

/** The current run of an event ([dayIdx] > 0) or its next one. */
data class Upcoming(
    val key: String, val emoji: String, val name: String,
    /** Empty for the events of every kingdom. */
    val kingdom: String,
    val start: Int, val end: Int, val dayIdx: Int,
    val main: Boolean, val highlight: Boolean,
    /** Start of the run after this one; null for one-off events. */
    val then: Int?,
) {
    fun daysLeft(today: Int): Int = maxOf(0, start - today)
}

/**
 * Every event with its days left on [today], soonest first: the ones shown in the agenda, plus those switched off
 * there because their alliance times show instead (Swordland, Tri-Alliance, Vikings). Events that come more than
 * once under one name keep the soonest. Kingdom events without a date are left out.
 */
fun upcoming(state: CompanionState, today: Int): List<Upcoming> {
    val alliances = state.characters.filter { it.on }.mapNotNull { state.alliances[it.alliance] }
    val timed = alliances.flatMap { it.timed }.filter { it.on && it.rule.type == "event" }.map { it.rule.ev }.toSet()
    val v = View(state.shared.anchor, emptyList(), emptyList())
    val out = ArrayList<Upcoming>()
    fun add(ev: CycleEvent, kingdom: String) {
        if (!ev.hasStart) return
        val h = currentOrNext(v, ev, today)
        out += Upcoming("c:${ev.id}", evEmoji(ev), ev.name, kingdom, h.start, h.end, h.dayIdx, ev.main, ev.highlight, h.start + max(1, ev.every))
    }
    fun add(sp: SpecialEvent, kingdom: String) {
        val s = dnum(sp.from) ?: return
        val h = specialHit(sp, today) ?: specialHit(sp, s) ?: return
        if (h.end >= today) out += Upcoming("s:${sp.id}", sp.emoji, sp.name, kingdom, h.start, h.end, if (h.start <= today) today - h.start + 1 else 0, false, false, null)
    }
    for (ev in state.shared.cycle) if (ev.on || ev.id in timed) add(ev, "")
    for (sp in state.shared.special) if (sp.on) add(sp, "")
    val ids = state.shared.cycle.map { it.id }.toSet()
    for (name in alliances.map { it.kingdom }.distinct()) {
        val k = state.kingdoms[name] ?: continue
        for (ev in k.cycle) if (ev.on && ev.id !in ids) add(ev, name)
        for (sp in k.special) if (sp.on) add(sp, name)
    }
    return out.sortedWith(compareBy({ it.start.coerceAtLeast(today) }, { it.dayIdx == 0 }, { it.end }, { it.name })).distinctBy { it.name to it.kingdom }
}

/** "now", "tomorrow" or "in 5 days". */
fun daysText(u: Upcoming, today: Int): String = when (val d = u.daysLeft(today)) {
    0 -> "now"
    1 -> "tomorrow"
    else -> "in $d days"
}

/** "day 2/6, ends Sat 26/12 · then Mon 18/01" or "Mon 28/12 – Sat 02/01". */
fun runDates(u: Upcoming): String = when {
    u.dayIdx > 0 -> (if (u.end > u.start) "day ${u.dayIdx}/${u.end - u.start + 1}, ends ${dayLabel(u.end)}" else "today only") + (u.then?.let { " · then ${dayLabel(it)}" } ?: "")
    u.end > u.start -> "${dayLabel(u.start)} – ${dayLabel(u.end)}"
    else -> dayLabel(u.start)
}

/** Mystic Trials running on day n. */
fun trialsOn(state: CompanionState, n: Int): List<Trial> = if (!state.settings.showTrials) emptyList() else state.trials.filter { wday(n) in it.days }
