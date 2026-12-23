package io.github.aenariel.ksdailycompanion.model

// Data model. The event and rule fields mirror KSDailyAgenda (index.html / events.json),
// so its events.json and its backups can be read without translation.

data class CycleEvent(
    val id: String,
    val emoji: String = "",
    val name: String,
    /** Day of the cycle it starts on; [NO_START] for a kingdom event added from events.json whose date is not set yet. */
    val start: Int,
    val len: Int,
    val every: Int,
    val on: Boolean = true,
    val showDay: Boolean = false,
    val maxDay: Int = 0,
    val endTime: String = "",
    val startTime: String = "",
    /** Days of the event to show (empty = every day), e.g. Viking Vengeance 1 and 3. */
    val days: List<Int> = emptyList(),
    /** Mark the last day (false for e.g. KvK Matchmaking). */
    val lastDay: Boolean = true,
    /** Stands out in the agenda (KvK, Castle Battle): a star before the icon and a coloured row. */
    val highlight: Boolean = false,
    /** The week's main event (Alliance Brawl, Strongest Governor, Alliance Mobilization, KvK): on top of each day. */
    val main: Boolean = false,
    /** Short name ("Mobilization"); empty = the full name. */
    val short: String = "",
    /** Kingdom event templates only: name and icon in Gen 4+ kingdoms (Desert Trial -> Champion's Way). */
    val gen4Name: String = "",
    val gen4Emoji: String = "",
) {
    val hasStart: Boolean get() = start != NO_START
    val shortOrName: String get() = short.ifBlank { name }
}

/** Start of a kingdom event whose date is not set yet: never shown until the user sets it. */
const val NO_START = Int.MIN_VALUE

const val STAR = "🌟"

/** The icon with the highlight star in front, as shown everywhere (the star is never typed in the icon). */
fun evEmoji(e: CycleEvent): String = if (e.highlight && !e.emoji.startsWith(STAR)) (if (e.emoji.isBlank()) STAR else "$STAR ${e.emoji}") else e.emoji

data class SpecialEvent(
    val id: String,
    val emoji: String = "",
    val name: String,
    val from: String,
    val to: String = "",
    val on: Boolean = true,
    val showDay: Boolean = false,
)

/** type: "every" (date + every N days), "date", "weekday" (days, 0 = Monday), "event" (ev, from..to, unless). */
data class Rule(
    val type: String,
    val date: String = "",
    val every: Int = 1,
    val ev: String = "",
    val from: Int = 1,
    val to: Int = 0,
    val unless: String = "",
    val days: List<Int> = emptyList(),
)

/** An alliance item with an hour, e.g. "Trap 1 at 20 UTC every 2 days" or "Swordland (Legion 2) at 12 UTC". */
data class TimedItem(
    val id: String,
    val on: Boolean = true,
    val emoji: String = "",
    val label: String,
    val time: String,
    val group: String = "",
    val rule: Rule,
)

/**
 * What events.json publishes: the global events and, optionally, game settings (Mystic Trials,
 * possible hours of Eternity's Reach and of the Friday battles, legion registration and battle days).
 */
data class Shared(
    val anchor: String,
    val cycle: List<CycleEvent>,
    val special: List<SpecialEvent>,
    val trials: List<Trial>? = null,
    val slots: Slots? = null,
    val legions: List<LegionDef>? = null,
    /** Kingdom events (format only; each kingdom keeps its own dates). */
    val kingdomEvents: List<CycleEvent>? = null,
    /** Votes and registrations that close at a set hour. */
    val deadlines: List<Deadline>? = null,
)

/** Possible hours (UTC). */
data class Slots(val eternity: List<Int>, val battles: List<Int>)

/**
 * A vote or registration of event [ev] that closes on its day [day] at [time] UTC ("24 UTC" = the end of that day).
 * [label] completes the event's name: "voting ends", "registration ends".
 */
data class Deadline(val id: String, val ev: String, val label: String, val day: Int, val time: String) {
    val key: String get() = "dl:$id"
}

/** A legion event: registration days and battle day, counted in days of event [ev]. */
data class LegionDef(val group: String, val ev: String, val regFrom: Int, val regTo: Int, val battleDay: Int)

data class Kingdom(val variant: String = "young", val cycle: List<CycleEvent> = emptyList(), val special: List<SpecialEvent> = emptyList())

data class Alliance(val kingdom: String, val timed: List<TimedItem>)

/**
 * A group of alliance items where a character takes part in only one per occurrence (the legions).
 * Registration runs on days regFrom..regTo of event [ev]; the character is asked which item applies.
 */
data class ChoiceGroup(val group: String, val ev: String, val regFrom: Int, val regTo: Int)

data class Character(
    val id: String,
    val name: String,
    val alliance: String,
    val on: Boolean = true,
    /** Keys switched off for this character: "t:<itemId>", "c:<eventId>", "g:<group>". */
    val off: Set<String> = emptySet(),
    /** Usual item per choice group (group -> item id, or "none"). */
    val usual: Map<String, String> = emptyMap(),
    /** ARGB colour shown on the agenda and notifications; 0 = not set yet. */
    val color: Int = 0,
)

/** Character colours, distinct on dark and light backgrounds. */
val PALETTE: List<Int> = listOf(
    0xFFE57373, 0xFF64B5F6, 0xFF81C784, 0xFFFFD54F, 0xFFBA68C8,
    0xFF4DD0E1, 0xFFFF8A65, 0xFFF06292, 0xFFA1887F, 0xFF90A4AE,
).map { it.toInt() }

/** First palette colour not used by another character (cycles when all are taken). */
fun nextColor(chars: List<Character>): Int {
    val used = chars.map { it.color }.toSet()
    return PALETTE.firstOrNull { it !in used } ?: PALETTE[chars.size % PALETTE.size]
}

/** Gives a colour to characters saved before colours existed. */
fun withColors(s: CompanionState): CompanionState {
    if (s.characters.none { it.color == 0 }) return s
    val out = ArrayList<Character>()
    for (c in s.characters) out += if (c.color != 0) c else c.copy(color = nextColor(out + s.characters.filter { it.color != 0 }))
    return s.copy(characters = out)
}

data class Settings(
    /** Minutes before the start. */
    val defaultLeads: List<Int> = listOf(720, 120),
    /** Per key ("t:<itemId>", "c:<eventId>", "g:<group>") override of the leads. */
    val leads: Map<String, List<Int>> = emptyMap(),
    val digestOn: Boolean = false,
    /** Minutes after 00:00 UTC. */
    val digestMin: Int = 8 * 60,
    /** When the legion question is asked on registration days, minutes after 00:00 UTC. */
    val promptMin: Int = 12 * 60,
    /** When the Eternity's Reach time is asked, the day before, minutes after 00:00 UTC. */
    val soloPromptMin: Int = 12 * 60,
    val eventsUrl: String = DEFAULT_EVENTS_URL,
    val showTrials: Boolean = true,
    /** Arena alert before the daily reset (00:00 UTC). */
    val arenaOn: Boolean = true,
    /** Minutes before the reset. */
    val arenaLead: Int = 15,
)

data class CompanionState(
    val schema: Int = SCHEMA,
    val sharedVersion: Int = 0,
    val shared: Shared,
    val kingdoms: Map<String, Kingdom>,
    val alliances: Map<String, Alliance>,
    val characters: List<Character> = emptyList(),
    /** character id -> (occurrence key "group@yyyy-mm-dd" -> item id or "none"). */
    val picks: Map<String, Map<String, String>> = emptyMap(),
    val choiceGroups: List<ChoiceGroup> = DEFAULT_CHOICE_GROUPS,
    val settings: Settings = Settings(),
    /** Sanctuary/Fortress battle hours per alliance and Friday: alliance -> (yyyy-mm-dd -> UTC hours). */
    val battles: Map<String, Map<String, List<Int>>> = emptyMap(),
    /** Mystic Trials by weekday, as in the agenda. */
    val trials: List<Trial> = DEFAULT_TRIALS,
    /** One-off reminders added on a day (castle office, a meeting…). */
    val notes: List<DayNote> = emptyList(),
)

/** A one-off reminder on a game day at a UTC time, with its own lead times; optionally tied to a character. */
data class DayNote(
    val id: String,
    val day: Int,
    val minute: Int,
    val text: String,
    val charId: String? = null,
    val leads: List<Int> = listOf(15),
)

/** One-off reminders are dropped this many days after their day. */
const val NOTE_KEEP_DAYS = 7

/** A Mystic Trial with its troop ratio, on weekdays (0 = Monday). */
data class Trial(val emoji: String, val name: String, val ratio: String, val days: List<Int>)

val DEFAULT_TRIALS = listOf(
    Trial("🎪", "Coliseum", "50/10/40", listOf(0, 1)),
    Trial("🌲", "Forest of Life", "50/15/35", listOf(2, 3)),
    Trial("💎", "Crystal Cave", "60/20/20", listOf(2, 3)),
    Trial("📜", "Knowledge Nexus", "50/20/30", listOf(4, 5)),
    Trial("🌋", "Molten Fort", "60/15/25", listOf(4, 5)),
    Trial("🗼", "Radiant Spire", "50/15/35", listOf(6)),
)

const val SCHEMA = 3
const val NONE = "none"
/** Pick saved for a [Deadline] the character has dealt with. */
const val DONE = "done"
const val DEFAULT_EVENTS_URL = "https://aenariel.github.io/KSDailyAgenda/events.json"

val DEFAULT_CHOICE_GROUPS = listOf(
    ChoiceGroup("Swordland Showdown", "swordland", 3, 4),
    ChoiceGroup("Tri-Alliance Clash", "triclash", 3, 4),
)

/**
 * Kingdom-specific events, from the agenda's allDefaultEvents() (the shared ones come from events.json).
 * Fishing Tournament and Mystic Divination run in every kingdom; Gen 4+ only turns Desert Trial into Champion's Way.
 */
fun defaultKingdom(variant: String): Kingdom {
    val old = variant == "old"
    return Kingdom(
        variant = if (old) "old" else "young",
        cycle = listOf(
            CycleEvent("fishing", "🎣", "Fishing Tournament", 1, 3, 28),
            desertEvent(old, CycleEvent("desert", "", "", 2, 3, 14)),
            CycleEvent("divination", "🔮", "Mystic Divination", 4, 2, 14),
            CycleEvent("cesares", "👹", "Cesares Fury", 12, 3, 28),
        ),
    )
}

private fun desertEvent(old: Boolean, e: CycleEvent) =
    e.copy(emoji = if (old) "🏆" else "🐺", name = if (old) "Champion's Way" else "Desert Trial")

/** Gen 4+ switch: renames Desert Trial / Champion's Way and keeps every date and on/off as they are. */
fun withVariant(k: Kingdom, old: Boolean): Kingdom =
    k.copy(variant = if (old) "old" else "young", cycle = k.cycle.map { if (it.id == "desert") desertEvent(old, it) else it })

fun defaultLegionTimes(): List<TimedItem> = listOf(
    TimedItem("sl-l1", true, "🏯", "Swordland (Legion 1)", "0 UTC", "Swordland Showdown", Rule("event", ev = "swordland", from = 7, to = 7)),
    TimedItem("sl-l2", true, "🏯", "Swordland (Legion 2)", "12 UTC", "Swordland Showdown", Rule("event", ev = "swordland", from = 7, to = 7)),
    TimedItem("tri-l1", true, "🏤", "Tri-Alliance (Legion 1)", "0 UTC", "Tri-Alliance Clash", Rule("event", ev = "triclash", from = 6, to = 6)),
    TimedItem("tri-l2", true, "🏤", "Tri-Alliance (Legion 2)", "12 UTC", "Tri-Alliance Clash", Rule("event", ev = "triclash", from = 6, to = 6)),
)

fun defaultAlliance(kingdom: String): Alliance = Alliance(
    kingdom,
    listOf(
        TimedItem("trap1", true, "🐻", "Trap 1", "20 UTC", BEAR_GROUP, Rule("every", date = "2026-11-12", every = 2)),
        TimedItem("trap2", true, "🐻", "Trap 2", "12 UTC", BEAR_GROUP, Rule("every", date = "2026-11-12", every = 2)),
    ) + defaultLegionTimes() + vikingItems(),
)

const val VIKING_GROUP = "Viking Vengeance"

/** Alliance event on days 1 and 3 of Viking Vengeance; no hour until the user sets one. */
fun vikingItems(): List<TimedItem> = listOf(
    TimedItem("vv1", true, "🪓", "Day 1", "", VIKING_GROUP, Rule("event", ev = "vikings", from = 1, to = 1)),
    TimedItem("vv3", true, "🪓", "Day 3", "", VIKING_GROUP, Rule("event", ev = "vikings", from = 3, to = 3)),
)

/** Adds the Viking Vengeance items to alliances saved before they existed. */
fun withVikings(s: CompanionState): CompanionState {
    if (s.alliances.values.all { a -> a.timed.any { it.group == VIKING_GROUP } }) return s
    return s.copy(alliances = LinkedHashMap(s.alliances.mapValues { (_, a) -> if (a.timed.any { it.group == VIKING_GROUP }) a else a.copy(timed = a.timed + vikingItems()) }))
}

/** A single-player event where each character picks a time slot (Eternity's Reach). */
data class SoloEvent(val id: String, val name: String, val slots: List<Int>) {
    val key: String get() = "s:$id"
}

val DEFAULT_ETERNITY_SLOTS = listOf(2, 5, 11, 14, 16, 18, 21)

/** Single-player events with their slots (from events.json when it publishes them). */
fun soloEvents(s: CompanionState): List<SoloEvent> =
    listOf(SoloEvent("eternity", "Eternity's Reach", s.shared.slots?.eternity?.takeIf { it.isNotEmpty() } ?: DEFAULT_ETERNITY_SLOTS))

/** Possible hours of the Friday battles (from events.json when it publishes them). */
fun battleSlots(s: CompanionState): List<Int> = s.shared.slots?.battles?.takeIf { it.isNotEmpty() } ?: BATTLE_SLOTS

/** Sanctuary & Fortress battles: every Friday, at the slot most voted at sign-up. */
const val BATTLE_KEY = "b:sanctuary"
const val BATTLE_TITLE = "Sanctuary & Fortress"
const val BATTLE_EMOJI = "🏰"
val BATTLE_SLOTS = listOf(3, 9, 13, 14, 17)
fun isBattleDay(n: Int): Boolean = wday(n) == 4

/** "#1130", "K1130", " 1130 " -> "1130"; other names unchanged. */
fun normKingdom(name: String): String = Regex("^\\s*[#Kk]?\\s*(\\d+)\\s*$").find(name)?.groupValues?.get(1) ?: name

/** Renames kingdoms like "K1130" or "#1130" to "1130" (and the alliances that use them). */
fun withKingdomNames(s: CompanionState): CompanionState {
    if (s.kingdoms.keys.all { normKingdom(it) == it }) return s
    val ks = LinkedHashMap<String, Kingdom>()
    val renamed = HashMap<String, String>()
    for ((name, k) in s.kingdoms) {
        val n = normKingdom(name)
        val target = if (n != name && n !in s.kingdoms && n !in ks) n else name
        ks[target] = k
        if (target != name) renamed[name] = target
    }
    return s.copy(kingdoms = ks, alliances = LinkedHashMap(s.alliances.mapValues { (_, a) -> renamed[a.kingdom]?.let { a.copy(kingdom = it) } ?: a }))
}

/** Keeps each global event's on/off from the current list, like the agenda does. */
fun mergeOnOff(current: Shared, incoming: Shared): Shared {
    val onOff = current.cycle.associate { it.id to it.on }
    return incoming.copy(cycle = withAppDefaults(incoming).cycle.map { e -> onOff[e.id]?.let { e.copy(on = it) } ?: e })
}

/** Global events this app switches off by default even when the published file has them on, like Swordland and
 *  Tri-Alliance: their alliance times already show in the agenda on the days they happen. */
val OFF_BY_DEFAULT = setOf("vikings")

fun withAppDefaults(shared: Shared): Shared =
    shared.copy(cycle = shared.cycle.map { if (it.id in OFF_BY_DEFAULT) it.copy(on = false) else it })

/** Schema 1 → 2: Viking Vengeance switched off once (it used to be on by default); later choices are kept. */
fun withSchema2(s: CompanionState): CompanionState =
    if (s.schema >= 2) s else s.copy(schema = 2, shared = withAppDefaults(s.shared))

/** The published main events, for states saved before [CycleEvent.main] existed. */
val MAIN_IDS = setOf("brawl", "sg", "mobilization", "kvkprep")

/** Schema 2 → 3: marks the main events once; from then on the published file decides. */
fun withSchema3(s: CompanionState): CompanionState =
    if (s.schema >= 3) s else s.copy(schema = 3, shared = s.shared.copy(cycle = s.shared.cycle.map { it.copy(main = it.main || it.id in MAIN_IDS) }))

/** Applies the game settings of the published file: Mystic Trials, legion registration days and battle days. */
fun applySharedConfig(s: CompanionState): CompanionState {
    var st = s
    st.shared.trials?.takeIf { it.isNotEmpty() }?.let { st = st.copy(trials = it) }
    val legions = st.shared.legions?.takeIf { it.isNotEmpty() } ?: return st
    val groups = legions.map { ChoiceGroup(it.group, it.ev, it.regFrom, it.regTo) }
    val byGroup = legions.associateBy { it.group }
    val alliances = LinkedHashMap(st.alliances.mapValues { (_, a) ->
        a.copy(timed = a.timed.map { t ->
            val l = byGroup[t.group]
            if (l != null && t.rule.type == "event") t.copy(rule = t.rule.copy(ev = l.ev, from = l.battleDay, to = l.battleDay)) else t
        })
    })
    return st.copy(choiceGroups = groups, alliances = alliances)
}

/** A newer events.json: global events (keeping on/off), its game settings and its kingdom events. */
fun withShared(s: CompanionState, incoming: Shared, version: Int): CompanionState =
    applyKingdomEvents(applySharedConfig(s.copy(shared = mergeOnOff(s.shared, incoming), sharedVersion = version)), incoming.kingdomEvents)

private fun forVariant(t: CycleEvent, old: Boolean): CycleEvent =
    if (old && t.gen4Name.isNotBlank()) t.copy(name = t.gen4Name, emoji = t.gen4Emoji.ifBlank { t.emoji }) else t

/**
 * Gives every kingdom the published kingdom events, like the agenda: an event it has (same id, or same name) takes the
 * new format (length, period, options) and keeps its dates, on/off, name and icon; one it lacks is added without a
 * date ([NO_START]). A new period keeps the current (or next) run on day [today] and repeats from there. Gen 4+ kingdoms get the Gen 4+ name while the event still has the published one. Own events stay.
 */
fun applyKingdomEvents(s: CompanionState, templates: List<CycleEvent>?, today: Int = dayOf(System.currentTimeMillis())): CompanionState {
    if (templates.isNullOrEmpty()) return s
    val kingdoms = LinkedHashMap<String, Kingdom>()
    for ((name, k) in s.kingdoms) {
        val old = k.variant == "old"
        val cycle = k.cycle.toMutableList()
        for (t in templates) {
            val f = forVariant(t, old)
            val names = listOf(t.name, t.gen4Name).filter { it.isNotBlank() }.map { it.lowercase() }
            val i = cycle.indexOfFirst { it.id == t.id }.takeIf { it >= 0 } ?: cycle.indexOfFirst { it.name.lowercase() in names }
            if (i < 0) {
                cycle += f.copy(start = NO_START, on = true, gen4Name = "", gen4Emoji = "")
                continue
            }
            val e = cycle[i]
            val other = forVariant(t, !old)
            val renamed = t.gen4Name.isNotBlank() && e.name == other.name
            cycle[i] = e.copy(
                id = t.id, len = f.len, every = f.every, showDay = f.showDay, maxDay = f.maxDay, startTime = f.startTime,
                endTime = f.endTime, days = f.days, lastDay = f.lastDay, highlight = f.highlight, short = f.short,
                name = if (renamed) f.name else e.name,
                emoji = if (renamed && (e.emoji.isBlank() || e.emoji == other.emoji)) f.emoji else e.emoji,
                start = startWithPeriod(s.shared.anchor, e, f.every, today),
            )
        }
        kingdoms[name] = k.copy(cycle = cycle)
    }
    return s.copy(kingdoms = kingdoms)
}

/** Published highlights; an unknown event with a star typed in its icon keeps it as a highlight. */
private val HIGHLIGHT_IDS = setOf("castle", "kvkmatch", "kvkprep", "kvkbattle")
private val KNOWN_IDS = setOf("brawl", "merchant", "swordland", "championship", "armament1", "armament2", "officer1", "officer2",
    "hallheroes", "sanctuary", "beasts", "sg", "glaives", "vikings", "eternity", "roulette", "brew", "allout", "castle",
    "mobilization", "triclash", "kvkmatch", "kvkprep", "kvkbattle", "fishing", "desert", "divination", "cesares")

/** The star is no longer typed in icons ("🌟 🏰"): it becomes the highlight. Runs on every load; no-op once done. */
fun withoutTypedStars(s: CompanionState): CompanionState {
    fun fix(e: CycleEvent): CycleEvent {
        if (!e.emoji.startsWith(STAR)) return e
        return e.copy(emoji = e.emoji.removePrefix(STAR).trim(), highlight = if (e.id in KNOWN_IDS) e.id in HIGHLIGHT_IDS else true)
    }
    if (s.shared.cycle.none { it.emoji.startsWith(STAR) } && s.kingdoms.values.none { k -> k.cycle.any { it.emoji.startsWith(STAR) } }) return s
    return s.copy(shared = s.shared.copy(cycle = s.shared.cycle.map(::fix)),
        kingdoms = LinkedHashMap(s.kingdoms.mapValues { (_, k) -> k.copy(cycle = k.cycle.map(::fix)) }))
}

/** One-off reminders older than [NOTE_KEEP_DAYS] days are dropped. */
fun withoutOldNotes(s: CompanionState, today: Int): CompanionState =
    if (s.notes.none { it.day < today - NOTE_KEEP_DAYS }) s else s.copy(notes = s.notes.filter { it.day >= today - NOTE_KEEP_DAYS })

/**
 * Resets event formats to the published ones: global events become [shared] exactly; each kingdom's default
 * events get the default name, length, period and switches back, keeping their dates. Custom events stay.
 */
fun resetFormats(s: CompanionState, shared: Shared, version: Int, today: Int = dayOf(System.currentTimeMillis())): CompanionState {
    val kingdoms = LinkedHashMap<String, Kingdom>()
    for ((name, k) in s.kingdoms) {
        val defs = withVariant(defaultKingdom(k.variant), k.variant == "old").cycle
        val ids = defs.map { it.id }.toSet()
        val mine = k.cycle.associateBy { it.id }
        val cycle = defs.map { d -> mine[d.id]?.let { d.copy(start = startWithPeriod(s.shared.anchor, it, d.every, today)) } ?: d } + k.cycle.filter { it.id !in ids }
        kingdoms[name] = k.copy(cycle = cycle)
    }
    return applyKingdomEvents(applySharedConfig(s.copy(shared = withAppDefaults(shared), sharedVersion = version, kingdoms = kingdoms)), shared.kingdomEvents, today)
}

/** First run: no kingdom, alliance or character; the user creates them. */
fun freshState(shared: Shared, sharedVersion: Int): CompanionState = CompanionState(
    sharedVersion = sharedVersion,
    shared = withAppDefaults(shared),
    kingdoms = emptyMap(),
    alliances = emptyMap(),
)

const val BEAR_GROUP = "Bear Traps"

/** Group-level reminder key: one setting for every item of a group (e.g. both Bear Traps). */
fun groupKey(group: String): String = "grp:$group"

/** Moves per-item reminder settings ("t:trap1") of grouped items to their group key, once. */
fun withGroupLeads(s: CompanionState): CompanionState {
    val leads = s.settings.leads.toMutableMap()
    var changed = false
    for (a in s.alliances.values) for (t in a.timed) {
        if (t.group.isBlank()) continue
        val v = leads.remove("t:${t.id}") ?: continue
        changed = true
        leads.putIfAbsent(groupKey(t.group), v)
    }
    return if (changed) s.copy(settings = s.settings.copy(leads = leads)) else s
}
