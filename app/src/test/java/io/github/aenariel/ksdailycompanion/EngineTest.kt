package io.github.aenariel.ksdailycompanion

import io.github.aenariel.ksdailycompanion.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Checks the port of the agenda's rules against known dates of the 28-day cycle anchored on 2026-11-09. */
class EngineTest {
    private val shared = Shared(
        "2026-11-09",
        listOf(
            CycleEvent("brawl", "🌟", "Alliance Brawl", 0, 7, 28, showDay = true, maxDay = 6, endTime = "12 UTC"),
            CycleEvent("swordland", "🏯", "Swordland Showdown", 0, 7, 14, on = false, short = "Swordland"),
            CycleEvent("triclash", "🏤", "Tri-Alliance Clash", 14, 6, 28, on = false, short = "Tri-Alliance"),
            CycleEvent("castle", "🌟 🏰", "Castle Battle", 12, 1, 28, startTime = "12 UTC"),
            CycleEvent("vikings", "\uE041", "Viking Vengeance", 8, 3, 14, days = listOf(1, 3), short = "Vikings"),
            CycleEvent("kvkmatch", "🌟 🏰", "KvK: Matchmaking Phase", 19, 2, 28, lastDay = false, highlight = true),
            CycleEvent("eternity", "🔅", "Eternity's Reach", 8, 1, 14),
        ),
        listOf(SpecialEvent("fantasy1", "✨", "Fantasy Theater", "2026-11-09", "2026-11-15")),
    )
    private val base = freshState(shared, 1).let {
        it.copy(kingdoms = mapOf("My kingdom" to defaultKingdom("young")), alliances = mapOf("My alliance" to defaultAlliance("My kingdom")))
    }
    private val view = viewFor(base, "My kingdom")
    private fun d(iso: String) = dnum(iso)!!
    private fun ms(iso: String, hhmm: String): Long {
        val (h, m) = hhmm.split(":").map { it.toInt() }
        return d(iso) * DAY_MS + (h * 60 + m) * MIN_MS
    }

    @Test fun dates() {
        assertEquals(0, wday(d("2026-11-09")))          // Monday
        assertEquals(3, wday(d("2026-11-26")))          // Thursday
        assertEquals("2026-11-26", diso(d("2026-11-26")))
        assertEquals(20 * 60, parseTime("20 UTC"))
        assertEquals(12 * 60 + 30, parseTime("12:30 UTC"))
        assertEquals(null, parseTime(""))
    }

    @Test fun cycle() {
        val brawl = view.event("brawl")!!
        assertEquals(1, cycleHit(view, brawl, d("2026-11-09"))!!.dayIdx)
        assertEquals(7, cycleHit(view, brawl, d("2026-11-15"))!!.dayIdx)
        assertEquals(null, cycleHit(view, brawl, d("2026-11-16")))
        assertEquals(1, cycleHit(view, brawl, d("2026-12-07"))!!.dayIdx)
        val tri = view.event("triclash")!!
        assertEquals(d("2026-11-23"), cycleHit(view, tri, d("2026-11-26"))!!.start)
        assertEquals(4, cycleHit(view, tri, d("2026-11-26"))!!.dayIdx)
    }

    @Test fun rules() {
        val trap = Rule("every", date = "2026-11-12", every = 2)
        assertTrue(ruleHits(view, trap, d("2026-11-14")))
        assertTrue(!ruleHits(view, trap, d("2026-11-13")))
        val sl = Rule("event", ev = "swordland", from = 7, to = 7)
        assertTrue(ruleHits(view, sl, d("2026-11-15")))
        assertTrue(!ruleHits(view, sl, d("2026-11-22")))
        assertTrue(ruleHits(view, sl, d("2026-11-29")))
        val tri = Rule("event", ev = "triclash", from = 6, to = 6)
        assertTrue(ruleHits(view, tri, d("2026-11-28")))
        val reg = Rule("event", ev = "swordland", from = 3, to = 4, unless = "triclash")
        assertTrue(ruleHits(view, reg, d("2026-11-11")))
        assertTrue(!ruleHits(view, reg, d("2026-11-25")))   // Tri-Alliance week
    }

    @Test fun legionPicks() {
        val pingu = Character("c1", "Pingu", "My alliance", usual = mapOf("Swordland Showdown" to "sl-l2"))
        val other = Character("c2", "Alt", "My alliance")
        var st = base.copy(characters = listOf(pingu, other), settings = Settings(defaultLeads = listOf(720, 120)))

        val occ = occurrences(st, d("2026-11-29"), d("2026-11-29")).filter { it.key == "g:Swordland Showdown" }
        val p = occ.first { it.charId == "c1" }
        assertEquals(Kind.TIMED, p.kind)
        assertEquals("Swordland (Legion 2)", p.title)
        assertEquals(ms("2026-11-29", "12:00"), p.atMs)
        assertEquals(Kind.CHOICE_PENDING, occ.first { it.charId == "c2" }.kind)

        // Registration days 3-4 of the week that starts 2026-11-23: questions for both characters
        val prompts = dueBetween(st, ms("2026-11-24", "23:00"), ms("2026-11-26", "23:00")).filterIsInstance<Due.Prompt>()
        assertEquals(2 * 2 * 2, prompts.size)   // 2 characters x 2 groups x 2 days
        assertEquals(ms("2026-11-25", "12:00"), prompts.first().fireAt)

        // Explicit "not playing" for Pingu: no reminders, no more questions for that occurrence
        st = st.copy(picks = mapOf("c1" to mapOf(occKey("Swordland Showdown", d("2026-11-23")) to NONE)))
        val due = dueBetween(st, ms("2026-11-25", "00:00"), ms("2026-11-30", "00:00"))
        assertTrue(due.none { it is Due.Reminder && it.occ.charId == "c1" && it.occ.key == "g:Swordland Showdown" })
        assertTrue(due.none { it is Due.Prompt && it.charId == "c1" && it.group.group == "Swordland Showdown" })

        // Pick Legion 1 (0 UTC on Sunday): reminders at 12:00 and 22:00 UTC on Saturday
        st = st.copy(picks = mapOf("c1" to mapOf(occKey("Swordland Showdown", d("2026-11-23")) to "sl-l1")))
        val r = dueBetween(st, ms("2026-11-28", "00:00"), ms("2026-11-29", "00:00"))
            .filterIsInstance<Due.Reminder>().filter { it.occ.key == "g:Swordland Showdown" }
        assertEquals(listOf(ms("2026-11-28", "12:00"), ms("2026-11-28", "22:00")), r.map { it.fireAt })
    }

    @Test fun mergedReminders() {
        val st = base.copy(characters = listOf(Character("a", "A", "My alliance"), Character("b", "B", "My alliance")))
        val traps = dueBetween(st, ms("2026-11-28", "00:00"), ms("2026-11-28", "23:59"))
            .filterIsInstance<Due.Reminder>().filter { it.occ.key == groupKey(BEAR_GROUP) && it.occ.title == "Trap 1" }
        // Trap 1 at 20 UTC on the 28th: 12h before (08:00) and 2h before (18:00), one reminder for both characters
        assertEquals(listOf(ms("2026-11-28", "08:00"), ms("2026-11-28", "18:00")), traps.map { it.fireAt })
        assertEquals(listOf("A (My alliance, My kingdom)", "B (My alliance, My kingdom)"), traps.first().charNames)
        // Castle Battle (day 13 of the cycle = 2026-11-21, 12 UTC) has a start time, so it is reminded too
        val castle = occurrences(st, d("2026-11-21"), d("2026-11-21")).filter { it.key == "c:castle" }
        assertEquals(2, castle.size)
        assertEquals(ms("2026-11-21", "12:00"), nextFire(st.copy(characters = st.characters.take(1),
            settings = Settings(defaultLeads = listOf(0))), ms("2026-11-21", "11:59")))
    }

    @Test fun formatting() {
        assertEquals(listOf(720, 120, 15), parseLeads("2h, 12h 15m"))
        assertEquals(listOf(90), parseLeads("1h30m"))
        assertEquals(listOf(180), parseLeads("3"))
        assertEquals(null, parseLeads("soon"))
        assertEquals("12h, 1h30m, 15m", fmtLeads(listOf(720, 90, 15)))
        val lis = ZoneId.of("Europe/Lisbon")
        assertEquals("12:00 UTC · 12:00 local", fmtBoth(ms("2026-11-29", "12:00"), lis))
        assertEquals("12:00 UTC · 13:00 local", fmtBoth(ms("2026-07-05", "12:00"), lis))
        assertEquals("23:30 UTC · 00:30 (+1d) local", fmtBoth(ms("2026-07-05", "23:30"), lis))
        assertEquals("Thu 26/11", dayLabel(d("2026-11-26")))
        val labels = dayEvents(view, d("2026-11-15")).map { dayEventLabel(it) }
        assertEquals(listOf("🌟 Alliance Brawl (day 6/7)", "✨ Fantasy Theater (day 7/7)"), labels)
    }

    @Test fun labelsColorsAndGlyphs() {
        assertEquals("#1130", kingdomTag("1130"))
        assertEquals("#1130", kingdomTag("#1130"))
        val st = base.copy(
            alliances = mapOf("Ffs" to defaultAlliance("1130")),
            kingdoms = mapOf("1130" to defaultKingdom("old")),
            characters = listOf(Character("a", "Pingu", "Ffs"), Character("b", "Pingu", "Ffs", color = PALETTE[0])),
        )
        assertEquals("Pingu (Ffs, #1130)", charLabel(st, st.characters[0]))
        val colored = withColors(st)
        assertEquals(listOf(PALETTE[1], PALETTE[0]), colored.characters.map { it.color })
        assertEquals("🌟 ⚔️", displayEmoji("🌟 \uE044"))
        assertEquals("🛡️ Armament Competition", withEmoji("\uE010", "Armament Competition"))
        assertEquals("Odd", withEmoji("\uE0FF", "Odd"))
    }

    @Test fun kingdomVariantAndDates() {
        val old = defaultKingdom("old")
        assertTrue(old.cycle.first { it.id == "fishing" }.on)          // Gen 4+ keeps the Fishing Tournament
        assertTrue(old.cycle.first { it.id == "divination" }.on)
        assertEquals("Champion's Way", old.cycle.first { it.id == "desert" }.name)
        val moved = old.copy(cycle = old.cycle.map { if (it.id == "desert") it.copy(start = 5) else it })
        val young = withVariant(moved, false)
        assertEquals("Desert Trial", young.cycle.first { it.id == "desert" }.name)
        assertEquals(5, young.cycle.first { it.id == "desert" }.start)   // dates survive the switch
        // "Desert Trial started on 2026-11-25" -> offset 2 in a 14-day cycle from 2026-11-09
        assertEquals(2, startFromDate(view, d("2026-11-25"), 14))
        val desert = viewFor(base, "My kingdom").event("desert")!!
        assertEquals(d("2026-11-25"), currentOrNext(view, desert, d("2026-11-27")).start)
        assertEquals(d("2026-12-09"), currentOrNext(view, desert, d("2026-11-28")).start)
    }

    @Test fun groupLeadsMigration() {
        val st = base.copy(settings = Settings(leads = mapOf("t:trap1" to listOf(30), "t:trap2" to listOf(30), "c:castle" to listOf(60))))
        val m = withGroupLeads(st)
        assertEquals(mapOf(groupKey(BEAR_GROUP) to listOf(30), "c:castle" to listOf(60)), m.settings.leads)
        assertEquals(m, withGroupLeads(m))
        assertTrue(freshState(shared, 1).alliances.isEmpty() && freshState(shared, 1).kingdoms.isEmpty())
    }

    @Test fun globalKingdomAndEnds() {
        val st = base.copy(kingdoms = mapOf("1130" to defaultKingdom("old")), alliances = mapOf("Ffs" to defaultAlliance("1130")))
        val n = d("2026-11-15")                            // last day of Alliance Brawl (ends 12 UTC)
        val g = globalEvents(st, n)
        val brawl = g.first { it.name == "Alliance Brawl" }
        assertEquals("Last day", eventStatus(brawl))
        assertEquals("ends 12:00 UTC", eventEndNote(brawl))
        assertEquals("Last day", eventStatus(g.first { it.name == "Fantasy Theater" }))
        val desert = kingdomEvents(st, "1130", d("2026-11-27")).first { it.key == "c:desert" }
        assertEquals("Last day", eventStatus(desert))
        assertEquals("day 1/3", eventStatus(kingdomEvents(st, "1130", d("2026-11-25")).first { it.key == "c:desert" }))
        assertTrue(kingdomEvents(st, "1130", d("2026-11-27")).none { it.name == "Alliance Brawl" })   // globals only once
    }

    @Test fun battlesAndVikings() {
        val st0 = base.copy(characters = listOf(Character("a", "Pingu", "My alliance")))
        val fri = d("2026-11-27")
        val tbd = occurrences(st0, fri, fri).filter { it.key == BATTLE_KEY }
        assertEquals(listOf(Kind.BATTLE_TBD), tbd.map { it.kind })
        assertTrue(occurrences(st0, d("2026-11-26"), d("2026-11-26")).none { it.key == BATTLE_KEY })
        val st = st0.copy(battles = mapOf("My alliance" to mapOf("2026-11-27" to listOf(14, 3))))
        assertEquals(listOf(3 * 60, 14 * 60), occurrences(st, fri, fri).filter { it.key == BATTLE_KEY }.map { it.minute })
        val r = dueBetween(st, ms("2026-11-27", "00:00"), ms("2026-11-27", "23:59")).filterIsInstance<Due.Reminder>().filter { it.occ.key == BATTLE_KEY }
        // default leads 12h and 2h: 03:00 - 2h, 14:00 - 12h, 14:00 - 2h (03:00 - 12h falls on Thursday)
        assertEquals(listOf(ms("2026-11-27", "01:00"), ms("2026-11-27", "02:00"), ms("2026-11-27", "12:00")), r.map { it.fireAt })
        // Vikings: no hour = no occurrence; Day 1 at 19:00 on the first day of Viking Vengeance (2026-11-17)
        assertTrue(occurrences(st0, d("2026-11-17"), d("2026-11-19")).none { it.key == groupKey(VIKING_GROUP) })
        val al = st0.alliances["My alliance"]!!
        val st2 = st0.copy(alliances = mapOf("My alliance" to al.copy(timed = al.timed.map { if (it.id == "vv1") it.copy(time = "19:00 UTC") else it })))
        val vv = occurrences(st2, d("2026-11-17"), d("2026-11-19")).filter { it.key == groupKey(VIKING_GROUP) }
        assertEquals(listOf(d("2026-11-17") to 19 * 60), vv.map { it.day to it.minute })
        // Agenda rows: short title, alliance label, character name alone
        assertEquals("Vikings", vv.single().title)
        assertEquals("Pingu", vv.single().who)
        assertEquals("My alliance, My kingdom", vv.single().where)
    }

    @Test fun shortNamesAndLabels() {
        assertEquals("Swordland", shortName(base, "Swordland Showdown")); assertEquals("Tri-Alliance", shortName(base, "Tri-Alliance Clash"))
        assertEquals("Vikings", shortName(base, VIKING_GROUP)); assertEquals("Eternity's Reach", shortName(base, "Eternity's Reach"))
        assertEquals("Ffs, #1130", allianceLabel("Ffs", "1130"))
        val st = base.copy(kingdoms = mapOf("1130" to defaultKingdom("old")), alliances = mapOf("Ffs" to defaultAlliance("1130")),
            characters = listOf(Character("a", "Pingu", "Ffs")))
        assertEquals("Pingu (Ffs, #1130)", charLabel(st, st.characters[0]))
        val pending = occurrences(st, d("2026-11-01"), d("2026-11-30")).filter { it.kind == Kind.CHOICE_PENDING && it.choice != null }
        assertTrue(pending.isNotEmpty() && pending.all { it.title in setOf("Swordland", "Tri-Alliance") && it.where == "Ffs, #1130" })
    }

    @Test fun kingdomNamesAndReset() {
        assertEquals("1130", normKingdom("#1130")); assertEquals("1130", normKingdom("K1130")); assertEquals("My kingdom", normKingdom("My kingdom"))
        val st = base.copy(kingdoms = mapOf("K1130" to defaultKingdom("old")), alliances = mapOf("Ffs" to defaultAlliance("K1130")))
        val r = withKingdomNames(st)
        assertEquals(setOf("1130"), r.kingdoms.keys); assertEquals("1130", r.alliances["Ffs"]!!.kingdom)
        // Reset formats: a shortened Fishing (2 days every 14) goes back to 3 every 28, keeping the run of that day
        val k = r.kingdoms["1130"]!!
        val edited = r.copy(kingdoms = mapOf("1130" to k.copy(cycle = k.cycle.map { if (it.id == "fishing") it.copy(len = 2, every = 14, start = 9, name = "Fish") else it } +
            CycleEvent("mine", "", "My event", 3, 1, 7))))
        val reset = resetFormats(edited, shared, 2, d("2026-11-18")).kingdoms["1130"]!!
        val fishing = reset.cycle.first { it.id == "fishing" }
        assertEquals(listOf(3, 28, 9), listOf(fishing.len, fishing.every, fishing.start))
        assertEquals("Fishing Tournament", fishing.name)
        assertEquals("Champion's Way", reset.cycle.first { it.id == "desert" }.name)
        assertTrue(reset.cycle.any { it.id == "mine" })
        assertTrue(withVikings(base).alliances.values.all { a -> a.timed.count { it.group == VIKING_GROUP } == 2 })
    }

    @Test fun eventOptionsAndEternity() {
        // Viking Vengeance is off by default in this app (its alliance times show instead), also after a schema-1 load
        assertTrue(globalEvents(base, d("2026-11-17")).none { it.key == "c:vikings" })
        assertFalse(withSchema2(base.copy(schema = 1, shared = shared)).shared.cycle.first { it.id == "vikings" }.on)
        val vOn = base.copy(shared = base.shared.copy(cycle = base.shared.cycle.map { if (it.id == "vikings") it.copy(on = true) else it }))
        assertTrue(withSchema2(vOn).shared.cycle.first { it.id == "vikings" }.on)   // schema 2: the user's choice stays
        assertTrue(mergeOnOff(vOn.shared, shared).cycle.first { it.id == "vikings" }.on)
        // Switched on, it shows on days 1 and 3 only; KvK Matchmaking has no last-day mark; one-day events say so
        assertTrue(globalEvents(vOn, d("2026-11-18")).none { it.key == "c:vikings" })
        assertEquals("day 3/3", eventStatus(globalEvents(vOn, d("2026-11-19")).first { it.key == "c:vikings" }).let { if (it == "Last day") "day 3/3" else it })
        // A one-off alliance time is past from the day after its date
        val feast = TimedItem("hf", true, "🍖", "Harvest Feast", "17 UTC", "", Rule("date", date = "2026-12-01"))
        assertFalse(isPastOneOff(feast, d("2026-12-01"))); assertTrue(isPastOneOff(feast, d("2026-12-02")))
        assertFalse(isPastOneOff(feast.copy(rule = Rule("every", date = "2026-12-01", every = 2)), d("2027-01-01")))
        val km = globalEvents(base, d("2026-11-29")).first { it.key == "c:kvkmatch" }
        assertEquals("day 2/2", eventStatus(km)); assertTrue(km.highlight)
        assertEquals("Today only", eventStatus(globalEvents(base, d("2026-11-17")).first { it.key == "c:eternity" }))
        // Eternity's Reach (2026-11-17): asked the day before at 12:00 UTC, then reminded at the picked slot
        val ch = Character("a", "Pingu", "My alliance")
        var st = base.copy(characters = listOf(ch))
        val e = occurrences(st, d("2026-11-17"), d("2026-11-17")).first { it.key == "s:eternity" }
        assertEquals(Kind.CHOICE_PENDING, e.kind)
        val asks = dueBetween(st, ms("2026-11-16", "00:00"), ms("2026-11-16", "23:59")).filterIsInstance<Due.SoloPrompt>()
        assertEquals(listOf(ms("2026-11-16", "12:00")), asks.map { it.fireAt })
        st = st.copy(picks = mapOf("a" to mapOf(e.solo!!.occKey to "14")))
        val r = dueBetween(st, ms("2026-11-17", "00:00"), ms("2026-11-17", "23:59")).filterIsInstance<Due.Reminder>().filter { it.occ.key == "s:eternity" }
        assertEquals(listOf(ms("2026-11-17", "02:00"), ms("2026-11-17", "12:00")), r.map { it.fireAt })
        assertTrue(dueBetween(st, ms("2026-11-16", "00:00"), ms("2026-11-16", "23:59")).none { it is Due.SoloPrompt })
    }

    @Test fun publishedSettings() {
        // events.json moves the Swordland battle to day 6 and registration to days 2-4, changes a ratio and the slots
        val st = base.copy(characters = listOf(Character("a", "Pingu", "My alliance")))
        val incoming = shared.copy(
            cycle = shared.cycle.map { if (it.id == "brawl") it.copy(on = true, len = 6) else it },
            trials = listOf(Trial("🎪", "Coliseum", "40/20/40", listOf(0, 1))),
            slots = Slots(listOf(3, 15), listOf(4, 10)),
            legions = listOf(LegionDef("Swordland Showdown", "swordland", 2, 4, 6), LegionDef("Tri-Alliance Clash", "triclash", 3, 4, 6)),
        )
        val off = st.copy(shared = st.shared.copy(cycle = st.shared.cycle.map { if (it.id == "brawl") it.copy(on = false) else it }))
        val r = withShared(off, incoming, 3)
        assertEquals(3, r.sharedVersion)
        assertTrue(!r.shared.cycle.first { it.id == "brawl" }.on)                       // own on/off kept
        assertEquals(6, r.shared.cycle.first { it.id == "brawl" }.len)                  // format from the file
        assertEquals("40/20/40", r.trials.single().ratio)
        assertEquals(listOf(3, 15), soloEvents(r).single().slots)
        assertEquals(listOf(4, 10), battleSlots(r))
        assertEquals(2, r.choiceGroups.first { it.group == "Swordland Showdown" }.regFrom)
        assertEquals(6, r.alliances["My alliance"]!!.timed.first { it.id == "sl-l1" }.rule.from)
        assertEquals(DEFAULT_ETERNITY_SLOTS, soloEvents(st).single().slots)            // nothing published: defaults
    }

    @Test fun arenaAlert() {
        val st = base.copy(characters = listOf(Character("a", "Pingu", "My alliance")))
        // default on, 15 minutes before 00:00 UTC
        val a = dueBetween(st, ms("2026-11-27", "00:00"), ms("2026-11-28", "00:00")).filterIsInstance<Due.Arena>()
        assertEquals(listOf(ms("2026-11-27", "23:45")), a.map { it.fireAt })
        assertEquals(dnum("2026-11-28"), a.single().resetDay)
        val st30 = st.copy(settings = st.settings.copy(arenaLead = 30))
        assertEquals(listOf(ms("2026-11-27", "23:30")), dueBetween(st30, ms("2026-11-27", "00:00"), ms("2026-11-28", "00:00")).filterIsInstance<Due.Arena>().map { it.fireAt })
        val off = st.copy(settings = st.settings.copy(arenaOn = false))
        assertTrue(dueBetween(off, ms("2026-11-27", "00:00"), ms("2026-11-28", "00:00")).none { it is Due.Arena })
        assertTrue(dueBetween(base, ms("2026-11-27", "00:00"), ms("2026-11-28", "00:00")).none { it is Due.Arena })   // no characters
    }

    @Test fun starFromHighlight() {
        val castle = CycleEvent("castle", "🌟 🏰", "Castle Battle", 12, 1, 28)
        val brawl = CycleEvent("brawl", "🌟 X", "Alliance Brawl", 0, 7, 28)
        val mine = CycleEvent("x1", "🌟 🎯", "My event", 3, 1, 7)
        val st = withoutTypedStars(base.copy(shared = base.shared.copy(cycle = listOf(castle, brawl)),
            kingdoms = mapOf("1" to Kingdom("young", listOf(mine), emptyList()))))
        val c = st.shared.cycle.first { it.id == "castle" }
        assertEquals("🏰", c.emoji); assertTrue(c.highlight); assertEquals("🌟 🏰", evEmoji(c))
        val b = st.shared.cycle.first { it.id == "brawl" }
        assertEquals("X", b.emoji); assertFalse(b.highlight); assertEquals("X", evEmoji(b))
        val m = st.kingdoms["1"]!!.cycle.single()
        assertEquals("🎯", m.emoji); assertTrue(m.highlight)
        assertEquals(st, withoutTypedStars(st))   // no-op once done
        // a stale file with the star still typed: never two stars
        assertEquals("🌟 🏰", evEmoji(castle.copy(highlight = true)))
    }

    @Test fun kingdomEventTemplates() {
        val sovereign = CycleEvent("sovereign", "👑", "Call of the Sovereign", 0, 3, 28)
        val desert = CycleEvent("desert", "🐺", "Desert Trial", 0, 3, 14, gen4Name = "Champion's Way", gen4Emoji = "🏆")
        val divination = CycleEvent("divination", "🔮", "Mystic Divination", 0, 2, 14)
        val mineSov = CycleEvent("abc123", "➰", "Call of the Sovereign", 13, 3, 28)
        val k2116 = defaultKingdom("young").let { it.copy(cycle = it.cycle.map { e -> if (e.id == "divination") e.copy(every = 28, start = 18) else e } + mineSov) }
        val k1130 = defaultKingdom("old")
        val st = applyKingdomEvents(base.copy(kingdoms = mapOf("2116" to k2116, "1130" to k1130)), listOf(desert, divination, sovereign))
        val a = st.kingdoms["2116"]!!.cycle.associateBy { it.id }
        val b = st.kingdoms["1130"]!!.cycle.associateBy { it.id }
        // matched by name: takes the id, keeps date, name and icon
        assertEquals(13, a["sovereign"]!!.start); assertEquals("➰", a["sovereign"]!!.emoji); assertFalse("abc123" in a)
        // missing: added without a date, never shown
        assertFalse(b["sovereign"]!!.hasStart)
        val v = View(base.shared.anchor, st.kingdoms["1130"]!!.cycle, emptyList())
        assertTrue((d("2026-11-01")..d("2026-12-31")).none { n -> dayEvents(v, n).any { it.name == "Call of the Sovereign" } })
        // format from the file, date kept (mod the new period)
        assertEquals(14, a["divination"]!!.every); assertEquals(4, a["divination"]!!.start)
        // Gen 4+ keeps its own name
        assertEquals("Champion's Way", b["desert"]!!.name); assertEquals("Desert Trial", a["desert"]!!.name)
        assertEquals(st, applyKingdomEvents(st, listOf(desert, divination, sovereign)))   // stable
    }

    @Test fun newPeriodKeepsTheRun() {
        val today = d("2026-12-22")
        val sov = CycleEvent("sovereign", "👑", "Call of the Sovereign", mod(today - d(base.shared.anchor), 28), 3, 28)
        val st = base.copy(kingdoms = mapOf("2116" to Kingdom("young", listOf(sov), emptyList())))
        val e = applyKingdomEvents(st, listOf(sov.copy(start = NO_START, every = 21)), today).kingdoms["2116"]!!.cycle.single()
        val v = View(base.shared.anchor, listOf(e), emptyList())
        assertEquals(21, e.every)
        assertEquals(today, currentOrNext(v, e, today).start)
        assertEquals(d("2027-01-12"), currentOrNext(v, e, today + 3).start)
    }

    @Test fun mainEvents() {
        val mob = CycleEvent("mobilization", "🏆", "Alliance Mobilization", 14, 6, 28)
        val old = base.copy(schema = 2, shared = Shared("2026-11-09", listOf(mob, CycleEvent("armament1", "", "Armament Competition", 0, 2, 14)), emptyList()))
        val st = withSchema3(old)
        assertEquals(listOf("c:mobilization"), globalEvents(st, d("2026-12-22")).filter { it.main }.map { it.key })
        val off = st.copy(shared = st.shared.copy(cycle = st.shared.cycle.map { it.copy(main = false) }))
        assertEquals(off, withSchema3(off))   // only once: the published file decides afterwards
    }

    @Test fun deadlines() {
        val chars = listOf(Character("a", "Pingu", "My alliance", color = 1), Character("b", "Mara", "My alliance", color = 2),
            Character("c", "Off", "My alliance", color = 3, off = setOf("g:Swordland Showdown")), Character("e", "Never", "My alliance", color = 4, usual = mapOf("Swordland Showdown" to NONE)))
        val st = base.copy(characters = chars, settings = base.settings.copy(arenaOn = false),
            shared = base.shared.copy(deadlines = listOf(Deadline("swordland-vote", "swordland", "voting ends", 2, "24 UTC"))))
        // Swordland is off in the agenda and still has its deadline: Tuesday 22/12, end of the day
        val day = d("2026-12-22")
        fun rows(s: CompanionState) = occurrences(s, day - 1, day + 5).filter { it.kind == Kind.DEADLINE }
        assertEquals(listOf("a", "b"), rows(st).map { it.charId }.sorted())
        val o = rows(st).first()
        assertEquals(day, o.day); assertEquals("24:00 UTC", o.utcText); assertEquals("Swordland: voting ends", o.title); assertEquals(ms("2026-12-23", "00:00"), o.atMs)
        fun due(s: CompanionState) = dueBetween(s, ms("2026-12-22", "00:00"), ms("2026-12-23", "00:00")).filterIsInstance<Due.Reminder>().filter { it.occ.kind == Kind.DEADLINE }
        assertEquals(listOf(ms("2026-12-22", "22:00")), due(st).map { it.fireAt })
        assertEquals(listOf("a", "b"), due(st)[0].charIds.sorted())
        // done: only that character, only that week; undone again
        val key = o.deadline!!.occKey
        val done = withDeadline(st, "a", key, true)
        assertEquals(listOf(listOf("b")), due(done).map { it.charIds })
        assertTrue(occurrences(done, day + 14, day + 14).filter { it.kind == Kind.DEADLINE }.none { it.deadline!!.done })
        assertEquals(due(st), due(withDeadline(done, "a", key, false)))
        // a legion already picked for the week counts as done
        val picked = st.copy(picks = mapOf("b" to mapOf(occKey("Swordland Showdown", d("2026-12-21")) to NONE)))
        assertTrue(rows(picked).first { it.charId == "b" }.deadline!!.viaPick); assertEquals(listOf("a"), due(picked)[0].charIds)
    }

    @Test fun daysUntilEvents() {
        val today = d("2026-12-22")
        val mob = CycleEvent("mobilization", "🏆", "Alliance Mobilization", 14, 6, 28, main = true)
        val off = CycleEvent("hallheroes", "🦸", "Hall of Heroes", 6, 3, 7, on = false)
        val undated = CycleEvent("sovereign", "👑", "Call of the Sovereign", NO_START, 3, 28)
        val st = base.copy(characters = listOf(Character("a", "Pingu", "My alliance", color = 1)), shared = base.shared.copy(cycle = base.shared.cycle + mob + off),
            kingdoms = mapOf("My kingdom" to Kingdom("young", listOf(undated, CycleEvent("desert", "🐺", "Desert Trial", 2, 3, 14)), emptyList())))
        val u = upcoming(st, today).associateBy { it.name }
        assertEquals("now", daysText(u["Alliance Mobilization"]!!, today))
        assertEquals("day 2/6, ends Sat 26/12 · then Mon 18/01", runDates(u["Alliance Mobilization"]!!))
        assertEquals("tomorrow", daysText(u["Desert Trial"]!!, today)); assertEquals("My kingdom", u["Desert Trial"]!!.kingdom)
        assertEquals("in 13 days", daysText(u["Alliance Brawl"]!!, today))
        assertTrue("Swordland Showdown" in u)      // off in the agenda, but the alliance has times for it
        assertFalse("Hall of Heroes" in u); assertFalse("Call of the Sovereign" in u); assertFalse("Fantasy Theater" in u)
        assertEquals(upcoming(st, today).map { it.daysLeft(today) }.sorted(), upcoming(st, today).map { it.daysLeft(today) })
    }

    @Test fun releaseVersions() {
        assertTrue(isNewerRelease("v0.3.2", "0.3.1"))
        assertTrue(isNewerRelease("v0.3.1", "0.3.1-dev.27"))   // a dev build comes before its release
        assertFalse(isNewerRelease("v0.3.0", "0.3.1-dev.27"))
        assertFalse(isNewerRelease("v0.3.1", "0.3.1"))
        assertTrue(isNewerRelease("v0.10.0", "0.9.9"))
        assertFalse(isNewerRelease("v0.4.0-beta", "0.3.1"))      // pre-release tags don't count
        assertFalse(isNewerRelease("latest", "0.3.1"))
    }

    @Test fun oneOffNotes() {
        val ch = Character("a", "Pingu", "My alliance", color = 1)
        val day = d("2026-12-03")
        val st = base.copy(characters = listOf(ch), settings = base.settings.copy(arenaOn = false, digestOn = false),
            notes = listOf(DayNote("n1", day, 30, "Castle office"), DayNote("n2", day, 18 * 60, "Meeting", "a", listOf(60, 0))))
        val occ = occurrences(st, day, day).filter { it.noteId != null }
        assertEquals(listOf("Castle office", "Meeting"), occ.map { it.title })
        assertEquals("", occ[0].who); assertEquals("Pingu", occ[1].who)
        val due = dueBetween(st, ms("2026-12-02", "23:00"), ms("2026-12-03", "23:59")).filterIsInstance<Due.Reminder>().filter { it.occ.noteId != null }
        assertEquals(listOf(ms("2026-12-03", "00:15"), ms("2026-12-03", "17:00"), ms("2026-12-03", "18:00")), due.map { it.fireAt }.sorted())
        assertTrue(due.first { it.occ.noteId == "n1" }.charNames.isEmpty())
        // dropped a week after their day
        assertEquals(2, withoutOldNotes(st, day + 7).notes.size)
        assertEquals(0, withoutOldNotes(st, day + 8).notes.size)
    }
}
