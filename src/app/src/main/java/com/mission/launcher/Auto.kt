package com.mission.launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Automation engine: 66 ready rules, every one OFF until you switch it on (or tap "Recommended").
 * A rule = time of day + optional conditions + an action. Each rule fires at most once a day.
 * Conditions use only data already in the app (study minutes, counters, exam date, weather, AQI).
 */
object Auto {
    private val IST = ZoneId.of("Asia/Kolkata")

    /** act: n = notification, nf = notification + small floating card, sync = Zite sync, wall = refresh wallpaper. */
    class Rule(val id: String, val group: String, val title: String, val spec: String, val msg: String, val act: String = "nf", val rec: Boolean = false)

    val rules: List<Rule> =
        listOf(
            // ---- study rhythm ----
            Rule("s01", "Study rhythm", "Morning start", "t=06:00", "Good morning. First block starts now: pick your hardest topic.", rec = true),
            Rule("s02", "Study rhythm", "Mid-morning check", "t=10:00;study<60", "One hour in and almost nothing logged. Start the timer.", rec = true),
            Rule("s03", "Study rhythm", "Noon progress", "t=13:00;study<180", "Less than 3 hours done by 1 pm. Plan the afternoon block now."),
            Rule("s04", "Study rhythm", "Afternoon slump", "t=15:30", "Slump time: stand up, water, then a 25-minute focused block.", "n"),
            Rule("s05", "Study rhythm", "Evening review", "t=18:30;study<240", "Under 4 hours so far. Two more focused blocks are still possible."),
            Rule("s06", "Study rhythm", "Streak at risk", "t=21:00;study<1", "No study logged today. Even 25 minutes keeps your streak alive.", rec = true),
            Rule("s07", "Study rhythm", "Night wrap-up", "t=22:00", "Wrap up. Write tomorrow's top 3 priorities.", rec = true),
            Rule("s08", "Study rhythm", "No priorities set", "t=08:00;top0", "You have no priorities for today. Set the top 3 in the Toolkit."),
            Rule("s09", "Study rhythm", "Weekend deep block", "t=07:00;dow=6", "Saturday: one long uninterrupted block of 3 hours today.", "n"),
            Rule("s10", "Study rhythm", "Sunday planning", "t=19:00;dow=7", "Sunday evening: plan the week and set targets.", rec = true),
            Rule("s11", "Study rhythm", "Monday reset", "t=06:30;dow=1", "New week. Review last week's report and pick 3 targets.", "n"),
            Rule("s12", "Study rhythm", "Friday review", "t=20:00;dow=5", "Friday: check this week's report and mistakes.", "n"),
            // ---- revision and practice ----
            Rule("r01", "Revision and practice", "Revision due (morning)", "t=07:30;rev>0", "You have topics due for revision today.", rec = true),
            Rule("r02", "Revision and practice", "Revision due (evening)", "t=19:30;rev>0", "Revision is still pending. Clear it before sleep."),
            Rule("r03", "Revision and practice", "Answer writing", "t=17:00;cnt:answers<1", "No answer written today. Write one now, 7 minutes."),
            Rule("r04", "Revision and practice", "Newspaper", "t=08:30;cnt:news<1", "Newspaper not read yet. 40 minutes, with notes.", rec = true),
            Rule("r05", "Revision and practice", "Newspaper (late)", "t=20:30;cnt:news<1", "Newspaper still not done. Skim headlines and editorials."),
            Rule("r06", "Revision and practice", "CSAT set", "t=16:00;cnt:csat<1", "No CSAT set today. 20 minutes is enough."),
            Rule("r07", "Revision and practice", "PYQ practice", "t=11:30;cnt:pyq<1", "Solve a PYQ set for your current topic."),
            Rule("r08", "Revision and practice", "Essay outline", "t=18:00;dow=3;cnt:essay<1", "Wednesday essay practice: write one outline.", "n"),
            Rule("r09", "Revision and practice", "Mistake log", "t=21:30", "Add today's mistakes to your mistake log.", "n"),
            Rule("r10", "Revision and practice", "Weekly mock", "t=09:00;dow=7", "Sunday mock day. Sit the test in exam conditions.", rec = true),
            // ---- exam countdown ----
            Rule("e01", "Exam countdown", "365 days to go", "t=08:00;days=365", "365 days left. Build the base, one subject at a time."),
            Rule("e02", "Exam countdown", "200 days to go", "t=08:00;days=200", "200 days left. Finish the first full syllabus pass."),
            Rule("e03", "Exam countdown", "100 days to go", "t=08:00;days=100", "100 days left. Tests and revision from now.", rec = true),
            Rule("e04", "Exam countdown", "75 days to go", "t=08:00;days=75", "75 days left. Two full mocks a week."),
            Rule("e05", "Exam countdown", "50 days to go", "t=08:00;days=50", "50 days left. Only your own notes and error log."),
            Rule("e06", "Exam countdown", "30 days to go", "t=08:00;days=30", "30 days left. Revise, test, sleep.", rec = true),
            Rule("e07", "Exam countdown", "15 days to go", "t=08:00;days=15", "15 days left. No new sources."),
            Rule("e08", "Exam countdown", "7 days to go", "t=08:00;days=7", "One week left. Check the admit card and centre."),
            Rule("e09", "Exam countdown", "Tomorrow", "t=20:00;days=1", "Exam tomorrow. Admit card, ID, pens, sleep early.", rec = true),
            // ---- health and focus ----
            Rule("h01", "Health and focus", "Water morning", "t=09:00", "Drink a glass of water.", "n"),
            Rule("h02", "Health and focus", "Water afternoon", "t=14:30", "Water time. A short walk helps too.", "n"),
            Rule("h03", "Health and focus", "Water evening", "t=18:00", "Water time. Stretch for two minutes.", "n"),
            Rule("h04", "Health and focus", "Eye rest", "t=11:00", "20-20-20: look 20 feet away for 20 seconds.", "n"),
            Rule("h05", "Health and focus", "Posture", "t=16:30", "Check posture and shoulders.", "n"),
            Rule("h06", "Health and focus", "Exercise", "t=05:45", "Move for 20 minutes before the day starts.", "n"),
            Rule("h07", "Health and focus", "Wind down", "t=22:30", "Phone down. Sleep is part of the syllabus.", "nf", true),
            Rule("h08", "Health and focus", "Distraction urge log", "t=20:00;cnt:urge<1", "Resisted a distraction today? Log it as a win.", "n"),
            // ---- weather and environment ----
            Rule("w01", "Weather and environment", "Bad air outside", "t=07:00;aqi>200", "AQI is above 200. Skip outdoor exercise today.", "n", true),
            Rule("w02", "Weather and environment", "Poor air (moderate)", "t=07:00;aqi>100", "AQI is above 100. Keep the morning walk short.", "n"),
            Rule("w03", "Weather and environment", "Fog", "t=06:30;fog", "Fog in Prayagraj. Good light-less morning: study indoors.", "n"),
            Rule("w04", "Weather and environment", "Rain", "t=07:00;rain", "Rain today. Take the day for a long library-style block.", "n"),
            Rule("w05", "Weather and environment", "Heat", "t=11:00;hot", "Very hot. Study in the coolest room, drink water.", "n"),
            Rule("w06", "Weather and environment", "Cold", "t=06:30;cold", "Cold morning. Warm up before the first block.", "n"),
            // ---- sync and system ----
            Rule("y01", "Sync and system", "Morning Zite sync", "t=06:00", "", "sync", true),
            Rule("y02", "Sync and system", "Afternoon Zite sync", "t=14:00", "", "sync"),
            Rule("y03", "Sync and system", "Night Zite sync", "t=23:00", "", "sync", true),
            Rule("y04", "Sync and system", "Wallpaper dawn", "t=05:30", "", "wall"),
            Rule("y05", "Sync and system", "Wallpaper noon", "t=12:00", "", "wall"),
            Rule("y06", "Sync and system", "Wallpaper dusk", "t=17:30", "", "wall"),
            Rule("y07", "Sync and system", "Wallpaper night", "t=19:30", "", "wall"),
            Rule("y08", "Sync and system", "Clear idle apps at noon", "t=13:00", "", "clean"),
            Rule("y09", "Sync and system", "Clear idle apps in the evening", "t=19:00", "", "clean"),
            Rule("y10", "Sync and system", "Sync syllabus and mocks at night", "t=22:15", "", "sync"),
            Rule("g01", "Targets", "Target behind schedule", "t=20:00;tbehind", "A target is behind its pace. Use tomorrow's slot for the weakest subject.", rec = true),
            Rule("g02", "Targets", "Daily targets summary", "t=21:30;tany", "Open the Targets card: see today's minutes and the topics still left.", "n", rec = true),
            Rule("g03", "Targets", "Sunday target review", "t=10:30;dow=7;tany", "Weekly review: tick finished topics, then adjust the finish dates.", "n"),
            Rule("g04", "Targets", "No target set", "t=09:00;notarget", "You have no target. Add one in the Targets card: subject, topics, finish date, daily time.", "n"),
            // ---- smart: linked to score, revision, backlog and quotes ----
            Rule("n01", "Smart", "Next-day briefing from yesterday's score", "t=06:15", "", "brief", true),
            Rule("n02", "Smart", "Carry missed topics to backlog", "t=00:10", "", "carry", true),
            Rule("n03", "Smart", "Save today's score", "t=23:55", "", "score", true),
            Rule("n04", "Smart", "Score is low today", "t=20:30;score<50", "Today's score is under 50. One focused block now still lifts it."),
            Rule("n05", "Smart", "Revision overdue", "t=18:00;late>0", "Some revisions are overdue. Clear the oldest first.", "nf", true),
            Rule("n06", "Smart", "Backlog is piling up", "t=17:30;backlog>3", "More than 3 topics in backlog. Start them from the Study slot card."),
            Rule("n07", "Smart", "Too much distraction", "t=21:00;dist>90", "Distraction apps crossed 90 minutes today. Tomorrow: phone away during blocks."),
            Rule("n08", "Smart", "Daily goal reached", "t=21:15;goal", "You hit your daily study goal. Log the win and sleep on time.", "n"),
            Rule("n09", "Smart", "Refresh lock-screen info", "t=06:00", "", "lockinfo"),
            Rule("n10", "Smart", "Studied offline? Add hours", "t=22:30;study<30", "Studied without the timer? Add the hours manually so your score is right.", "n"),
            Rule("n11", "Smart", "Saturday mock reminder", "t=08:30;dow=6", "Saturday: sit one full mock under exam conditions.", "n"),
            Rule("n12", "Smart", "Monday weak-topic target", "t=07:00;dow=1", "New week: open Prelims pace and make a target from your weakest topics.", "n"),
            Rule("n13", "Smart", "Morning philosophy quote", "t=07:00", "", "quote"),
            Rule("n14", "Smart", "Evening philosophy quote", "t=15:10", "", "quote"),
            // ---- planner, water, streak and notebook automations ----
            Rule("a01", "Planner", "Add due revisions to today's plan", "t=07:05", "", "addrev", true),
            Rule("a02", "Planner", "Roll unfinished tasks to tomorrow", "t=23:50", "", "roll", true),
            Rule("a16", "Planner", "Tasks left this evening", "t=20:30;tasks>0", "You still have open tasks today. Finish the smallest one first."),
            Rule("a17", "Planner", "Tasks left at night", "t=22:00;tasks>0", "Open tasks remain. The night roll-over will move them to tomorrow."),
            Rule("a03", "Notebook", "Sync Notebook (morning)", "t=06:05", "", "nbsync", true),
            Rule("a04", "Notebook", "Sync Notebook (noon)", "t=13:05", "", "nbsync"),
            Rule("a05", "Notebook", "Sync Notebook (night)", "t=21:05", "", "nbsync"),
            Rule("a18", "Notebook", "Wrong bank is growing", "t=09:30;wrong>5", "More than 5 mock mistakes are still To Revise. Open Notebook, Wrong bank."),
            Rule("a19", "Notebook", "Wrong bank is large", "t=19:00;wrong>10", "More than 10 mock mistakes are waiting. Clear 3 tonight."),
            Rule("a06", "Water", "Very low water by mid-morning", "t=10:30;water<500", "Less than 500 ml so far. Drink a glass now."),
            Rule("a07", "Water", "Low water in the afternoon", "t=15:00;water<1500", "Under 1.5 L by 3 pm. Keep a bottle next to your desk."),
            Rule("a08", "Water", "Catch up on water", "t=20:00;water<2500", "Under 2.5 L today. Sip steadily till 9 pm instead of drinking at once."),
            Rule("a24", "Water", "Water goal reached", "t=21:45;water>=3000", "Water goal reached today. Good habit.", "n"),
            Rule("a09", "Study", "No study by lunchtime", "t=12:30;notimer;study<30", "Half the day is gone with almost no study. Start a 25 minute block now."),
            Rule("a10", "Study", "Under 2 hours by 4 pm", "t=16:00;notimer;study<120", "Under 2 hours so far. One more block before dinner keeps the day on track."),
            Rule("a11", "Study", "Weak day yesterday", "t=07:45;yscore<50", "Yesterday scored under 50. Start today with your hardest topic while you are fresh."),
            Rule("a23", "Study", "Weak yesterday and little study today", "t=18:30;yscore<50;study<60", "Two weak days in a row hurt momentum. One focused hour tonight breaks the pattern."),
            Rule("a12", "Streak", "7-day streak", "t=21:30;streak=7", "7 days in a row. Protect it tonight.", "n"),
            Rule("a13", "Streak", "14-day streak", "t=21:30;streak=14", "14 days in a row. This is how rank 300 is built.", "n"),
            Rule("a14", "Streak", "30-day streak", "t=21:30;streak=30", "30 days in a row. One full month of discipline.", "n"),
            Rule("a15", "Streak", "100-day streak", "t=21:30;streak=100", "100 days in a row. Few people ever do this.", "n"),
            Rule("a20", "Review", "Saturday weekly review", "t=18:00;dow=6", "Weekly review: open Score history and compare this week with last."),
            Rule("a21", "Review", "Sunday next-week targets", "t=21:00;dow=7", "Plan next week: set targets in the Targets card and check Prelims pace."),
            Rule("a22", "Review", "Wednesday midweek check", "t=21:00;dow=3", "Midweek check: are your targets on pace? Fix the gap while there is time."),
            // ---- study guard and Zite ----
            Rule("z01", "Study guard and Zite", "Push timer log to Zite (noon)", "t=12:45", "", "zflush"),
            Rule("z02", "Study guard and Zite", "Push timer log to Zite (night)", "t=23:10", "", "zflush", true),
            Rule("z03", "Study guard and Zite", "Time-waste report", "t=21:20;waste>10", "", "guardrep", true),
            Rule("z04", "Study guard and Zite", "Over 30 minutes wasted", "t=18:00;waste>30", "More than 30 minutes went to videos or distraction apps today. Next block: phone in another room."),
            Rule("z05", "Study guard and Zite", "Guard blocked you 3 times", "t=20:45;strikes>=3", "The study guard stopped you 3 or more times today. Decide tomorrow's study spot now."),
            Rule("z06", "Study guard and Zite", "Clean focus day", "t=21:30;waste<1;study>=120", "No time-waste detected and 2+ hours studied. That is a clean focus day.", "n"),
            Rule("z07", "Study guard and Zite", "Zite log is stuck", "t=09:15;zq>20", "More than 20 timer log entries are waiting to reach Zite. Check the internet and the Zite key.", "n"),
            // ---- coaching ----
            Rule("c01", "Coaching", "Pre-block ritual", "t=09:45;notimer", "Phone in another room, water ready, notes open. Then start the timer.", "n"),
            Rule("c02", "Coaching", "Second deep-work window", "t=14:15;notimer;study<240", "Second deep-work window: 90 minutes, one subject only."),
            Rule("c03", "Coaching", "Break after long study", "t=12:00;study>=150", "2.5 hours done. Take a 20 minute break away from the screen.", "n"),
            Rule("c04", "Coaching", "Post-lunch revision", "t=14:00;rev>0", "After lunch is the best time to clear revision. Start with the oldest.", "n"),
            Rule("c05", "Coaching", "Tuesday ethics case", "t=17:30;dow=2", "Tuesday: solve one GS4 case study and underline the stakeholders.", "n"),
            Rule("c06", "Coaching", "Philosophy first hour", "t=06:45", "Optional first hour: one thinker, one concept, two lines you can write in an answer.", "n"),
            Rule("c07", "Coaching", "Hindi answer writing", "t=19:45;cnt:answers<1", "Write one answer in Hindi tonight. Intro, body, conclusion in 150 words."),
            Rule("c08", "Coaching", "Sleep guard", "t=23:15;study>=1", "Lights out. A rested mind remembers more than an extra hour."),
            Rule("c09", "Coaching", "Recover from a low score", "t=07:20;yscore<50", "Yesterday was low. Start with a small win: 25 minutes on your easiest topic.", "n"),
            Rule("c10", "Coaching", "Thursday current affairs", "t=19:15;dow=4", "Thursday: review this week's current affairs notes in the Notebook.", "n"),
            Rule("c11", "Coaching", "Sunday mock analysis", "t=11:00;dow=7", "Analyse every mistake from the last mock before starting a new one.", "n"),
            Rule("c12", "Coaching", "Month start", "t=08:15;dom=1", "New month. Set 3 monthly targets in the Targets card.", "n"),
            Rule("c13", "Coaching", "Wednesday syllabus check", "t=22:05;dow=3", "Midweek: tick the syllabus topics you finished and move the rest.", "n"),
            Rule("c14", "Coaching", "Water check", "t=16:00;water<4", "Less than 4 glasses so far. Drink one now before the evening block.", "n"),
            Rule("c15", "Coaching", "Revision backlog", "t=20:30;rev>5", "More than 5 revisions are waiting. Clear 3 before dinner.", "n"),
            Rule("c16", "Coaching", "Friday weekly review", "t=21:00;dow=5", "Friday: review the week's score and set next week's two targets.", "n"),
            Rule("c17", "Coaching", "No study yet", "t=11:30;study<30;notimer", "Almost noon with under 30 minutes studied. Start a 25 minute block now."),
        )

    // ---------------- state ----------------
    private fun onSet(): MutableSet<String> = Store.s("auto_on").split("\u001f").filter { it.isNotEmpty() }.toMutableSet()

    fun enabled(id: String) = id in onSet()

    fun setEnabled(id: String, on: Boolean) {
        val s = onSet()
        if (on) s.add(id) else s.remove(id)
        Store.put("auto_on", s.joinToString("\u001f"))
    }

    private fun timeOf(r: Rule): LocalTime {
        val o = Store.s("auto_t_${r.id}")
        val raw = o.ifBlank { r.spec.split(";").first { it.startsWith("t=") }.removePrefix("t=") }
        return try {
            LocalTime.parse(raw)
        } catch (e: Exception) {
            LocalTime.of(8, 0)
        }
    }

    private fun conditionsOk(c: Context, r: Rule, today: LocalDate): Boolean {
        for (p in r.spec.split(";")) {
            if (p.startsWith("t=")) continue
            val ok =
                when {
                    p.startsWith("study<") -> Repo.minutesOn(today) < p.removePrefix("study<").toInt()
                    p.startsWith("cnt:") -> {
                        val (id, n) = p.removePrefix("cnt:").split("<")
                        Toolkit.count(id) < n.toInt()
                    }
                    p == "rev>0" -> Store.rows("tk_rev").any { !it.optBoolean("done") && (try { LocalDate.parse(it.optString("due")) } catch (e: Exception) { LocalDate.MAX }) <= today }
                    p.startsWith("aqi>") -> Store.i("aqi_us", -1) > p.removePrefix("aqi>").toInt()
                    p == "fog" -> Weather.cached()?.code in listOf(45, 48)
                    p == "rain" -> (Weather.cached()?.code ?: 0).let { it in 51..67 || it in 80..82 || it in 95..99 }
                    p == "hot" -> (Weather.cached()?.temperatureC ?: 0.0) >= 40.0
                    p == "cold" -> (Weather.cached()?.temperatureC ?: 99.0) <= 8.0
                    p.startsWith("dow=") -> today.dayOfWeek.value == p.removePrefix("dow=").toInt()
                    p.startsWith("days=") -> ChronoUnit.DAYS.between(today, Repo.examDate()) == p.removePrefix("days=").toLong()
                    p == "tbehind" -> Targets.all().any { Targets.status(it).first.let { st -> st.startsWith("Behind") || st == "Overdue" } }
                    p == "tany" -> Targets.all().isNotEmpty()
                    p == "notarget" -> Targets.all().isEmpty()
                    p.startsWith("score<") -> DayScore.compute(c, today).total < p.removePrefix("score<").toInt()
                    p == "late>0" -> Store.rows("revisions").any { Repo.overdue(it) > 0 }
                    p.startsWith("backlog>") -> Review.backlogKeys().size > p.removePrefix("backlog>").toInt()
                    p.startsWith("dist>") -> Usage.granted(c) && (Usage.today(c).filter { it.key in Usage.distraction() }.values.sum() / 60000) > p.removePrefix("dist>").toLong()
                    p == "goal" -> Repo.minutesOn(today) >= Store.i("study_goal_min", 360)
                    p.startsWith("study>=") -> Repo.minutesOn(today) >= p.removePrefix("study>=").toInt()
                    p.startsWith("water<") -> Repo.waterOn(today) < p.removePrefix("water<").toInt()
                    p.startsWith("water>=") -> Repo.waterOn(today) >= p.removePrefix("water>=").toInt()
                    p.startsWith("streak=") -> Repo.streak() == p.removePrefix("streak=").toInt() && Repo.minutesOn(today) > 0
                    p == "tasks>0" -> Store.rows("tasks").any { it.optString("date") == today.toString() && !it.optBoolean("done") }
                    p == "notimer" -> !TimerState.active()
                    p.startsWith("yscore<") -> DayScore.compute(c, today.minusDays(1)).total < p.removePrefix("yscore<").toInt()
                    p.startsWith("wrong>") -> Notebook.items().count { it.kind == 1 && it.chips.any { ch -> ch.first == "To Revise" } } > p.removePrefix("wrong>").toInt()
                    p.startsWith("waste>") -> StudyGuard.wasteTodayMs() / 60000 > p.removePrefix("waste>").toLong()
                    p.startsWith("waste<") -> StudyGuard.wasteTodayMs() / 60000 < p.removePrefix("waste<").toLong()
                    p.startsWith("strikes>=") -> StudyGuard.strikesToday() >= p.removePrefix("strikes>=").toInt()
                    p.startsWith("zq>") -> ZiteLog.pending() > p.removePrefix("zq>").toInt()
                    p.startsWith("dom=") -> today.dayOfMonth == p.removePrefix("dom=").toInt()
                    p == "top0" -> Store.rows("tk_top").none { it.optString("d") == today.toString() }
                    else -> true
                }
            if (!ok) return false
        }
        return true
    }

    // ---------------- scheduling ----------------
    private fun nextFire(): Long? {
        val now = LocalDateTime.now(IST)
        val on = onSet()
        var best: Long? = null
        for (r in rules) {
            if (r.id !in on) continue
            var cand = now.toLocalDate().atTime(timeOf(r))
            if (!cand.isAfter(now) || Store.s("auto_fired_${r.id}") == now.toLocalDate().toString()) cand = cand.plusDays(1)
            val ms = cand.atZone(IST).toInstant().toEpochMilli()
            if (best == null || ms < best) best = ms
        }
        return best
    }

    fun schedule(c: Context) {
        val at = nextFire()
        if (at == null) Sched.cancelAuto(c) else Sched.auto(c, at)
    }

    /** Runs due rules. Safe to call any time (alarm, hourly tick, boot): each rule fires once a day, at most 90 minutes late. */
    fun fire(c: Context) {
        try {
            Boot.ensure(c)
            val now = LocalDateTime.now(IST)
            val today = now.toLocalDate()
            val on = onSet()
            for (r in rules) {
                if (r.id !in on) continue
                if (Store.s("auto_fired_${r.id}") == today.toString()) continue
                val late = ChronoUnit.MINUTES.between(today.atTime(timeOf(r)), now)
                if (late < 0 || late > 90) continue
                Store.put("auto_fired_${r.id}", today.toString())
                try {
                    if (!conditionsOk(c, r, today)) continue
                    run(c, r)
                } catch (e: Exception) {
                    Log.e("auto-rule-" + r.id, e)
                }
            }
        } catch (e: Exception) {
            Log.e("auto", e)
        } finally {
            schedule(c)
        }
    }

    private fun run(c: Context, r: Rule) {
        when (r.act) {
            "sync" -> Zite.sync(c)
            "zflush" -> ZiteLog.flush()
            "guardrep" -> {
                val w = StudyGuard.wasteTodayMs() / 60000
                notify(c, Rule(r.id, r.group, "Time-waste report", r.spec, "$w min went to non-study video or apps today, ${StudyGuard.strikesToday()} guard stops. Study today: ${fmtMins(Repo.minutesOn(Targets.today()))}.", "n"))
            }
            "clean" -> Cleaner.run(c)
            "wall" -> if (Wallpaper.enabled()) Wallpaper.apply(c, true)
            "carry" -> Carry.run(c)
            "nbsync" -> Notebook.sync(c)
            "addrev" -> {
                val today = Targets.today().toString()
                val have = Store.rows("tasks").filter { it.optString("date") == today }.map { it.optString("text") }.toSet()
                Repo.revisionsDue().take(8).forEach { rv -> if (("Revise: " + rv.optString("topic")) !in have) Repo.addTask("Revise: " + rv.optString("topic")) }
            }
            "roll" -> {
                val today = Targets.today()
                val tomorrow = today.plusDays(1).toString()
                Store.rows("tasks").filter { it.optString("date") == today.toString() && !it.optBoolean("done") }.forEach { t ->
                    Store.update("tasks", t.optString("id")) { o -> o.put("date", tomorrow) }
                }
            }
            "lockinfo" -> LockInfo.update(c)
            "score" -> {
                // the rule can fire just after midnight: save the day it was meant for
                val d = if (java.time.LocalTime.now(Repo.zone()).hour < 3) Targets.today().minusDays(1) else Targets.today()
                DayScore.save(DayScore.compute(c, d), d, false)
            }
            "brief" -> notify(c, Rule(r.id, r.group, r.title, r.spec, DayScore.briefing(c).ifBlank { "No score from yesterday yet. Start the first block early." }, "n"))
            "quote" -> {
                val q = Thinkers.quoteForSlot()
                notify(c, Rule(r.id, r.group, "Philosophy: " + q.who, r.spec, "\u201C" + q.text + "\u201D\n" + q.hi, "n"))
            }
            else -> {
                notify(c, r)
                if (r.act == "nf") card(c, r)
            }
        }
    }

    private fun notify(c: Context, r: Rule) {
        try {
            val open = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("open", "auto_detail").putExtra("rule", r.id)
            val nid = 4300 + rules.indexOfFirst { it.id == r.id }.coerceAtLeast(0)
            // dynamic messages (briefing, quote) are remembered so the detail page can show them
            if (r.msg.isNotBlank()) Store.put("auto_last_" + r.id, r.msg)
            val pi = PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n =
                Notification.Builder(c, CH_INFO)
                    .setSmallIcon(android.R.drawable.ic_menu_agenda)
                    .setContentTitle(r.title)
                    .setContentText(r.msg)
                    .setStyle(Notification.BigTextStyle().bigText(r.msg))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build()
            c.nm().notify(nid, n)
        } catch (e: Exception) {
            Log.e("auto-notify", e)
        }
    }

    private fun card(c0: Context, r: Rule) {
        val c = c0.applicationContext
        if (!c.canOverlay()) return
        val tag = "auto_${r.id}"
        val box =
            LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                background = T.round(T.cardSolid, 18, 1, T.accent)
                padDp(12, 10, 12, 10)
                T.elevate(this, 8, 18)
            }
        box.addView(c.text(r.title, 13f, 2))
        box.addView(c.text(r.msg, 11.5f, 0, T.text2), lp(-1, -2, 4))
        val row = c.hbox()
        row.addView(
            c.pill("Open", null, true, T.accent) {
                c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("open", "auto_detail").putExtra("rule", r.id))
                Overlay.remove(c, tag)
            },
            lpm(-2, -2, 0, 0, 8, 0),
        )
        row.addView(c.pill("Dismiss", null, false) { Overlay.remove(c, tag) })
        box.addView(row, lp(-2, -2, 8))
        val dm = c.resources.displayMetrics
        val lp =
            Overlay.params(T.dp(230)).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dm.widthPixels - T.dp(230) - T.dp(12)
                y = T.dp(110)
            }
        Overlay.draggable(c, box, lp, tag)
        Overlay.show(c, tag, box, lp, 60_000L)
    }

    /** What a tap on a rule's notification or floating card shows: the full message and what to do, not the settings list. */
    fun detail(a: android.app.Activity, id: String?) {
        val r = rules.firstOrNull { it.id == id } ?: run { open(a); return }
        val t = timeOf(r)
        val box = a.vbox()
        box.padDp(20, 8, 20, 4)
        box.addView(PyqUi.chip(a, r.group, T.accent))
        box.addView(a.text(r.msg.ifBlank { Store.s("auto_last_" + r.id, "").ifBlank { r.title } }, 14f, 0, T.text), lp(-1, -2, 10))
        box.addView(a.text("Runs daily around " + "%02d:%02d".format(t.hour, t.minute), 11.5f, 1, T.text3), lp(-1, -2, 8))
        val b = Dlg.builder(a).setTitle(r.title).setView(box).setPositiveButton("Done", null)
        if (r.id[0] == 's' || r.id[0] == 'r') b.setNeutralButton("Open tool") { _, _ -> Toolkit.open(a) }
        b.setNegativeButton("All reminders") { _, _ -> open(a) }
        b.show()
    }

    // ---------------- screen ----------------
    fun open(c: Context) {
        val box = c.vbox()
        fun fill() {
            box.removeAllViews()
            val on = onSet()
            box.addView(c.text("${on.size} of ${rules.size} rules on. Every rule fires at most once a day and is off until you switch it on.", 11.5f, 0, T.text3))
            val r0 = c.hbox(false)
            r0.addView(
                c.pill("Recommended (${rules.count { it.rec }})", "bolt", true, T.accent) {
                    rules.filter { it.rec }.forEach { setEnabled(it.id, true) }
                    schedule(c)
                    fill()
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
            r0.addView(
                c.pill("All off", null, false) {
                    Store.put("auto_on", "")
                    schedule(c)
                    fill()
                },
            )
            box.addView(r0, lp(-2, -2, 10))
            var last = ""
            rules.forEach { r ->
                if (r.group != last) {
                    last = r.group
                    box.addView(c.text(r.group.uppercase(), 11.5f, 2, T.text3), lp(-1, -2, 14))
                }
                val isOn = r.id in on
                val t = timeOf(r)
                val line =
                    c.hbox().apply {
                        background = T.round(T.inset, 14)
                        padDp(10, 8, 10, 8)
                        addView(c.icon(if (isOn) "checkc" else "bell", if (isOn) T.sage else T.text3, 20, 1.9f))
                        addView(
                            c.vbox().apply {
                                addView(c.text(r.title, 13f, 2, T.text, 1))
                                addView(c.text("%02d:%02d".format(t.hour, t.minute) + (if (r.msg.isNotBlank()) "  -  " + r.msg else if (r.act in listOf("brief", "quote")) "  -  sends a live message" else "  -  runs quietly"), 10.5f, 0, T.text3, 2), lp(-1, -2, 2))
                            },
                            lpm(0, -2, 10, 0, 0, 0, 1f),
                        )
                        tap {
                            Dlg.choose(c, r.title, listOf(if (isOn) "Turn off" else "Turn on", "Change time")) { k ->
                                if (k == 0) {
                                    setEnabled(r.id, !isOn)
                                    schedule(c)
                                    fill()
                                } else {
                                    Dlg.time(c, t) { hm ->
                                        Store.put("auto_t_${r.id}", hm)
                                        Store.put("auto_fired_${r.id}", "")
                                        schedule(c)
                                        fill()
                                    }
                                }
                            }
                        }
                    }
                box.addView(line, lp(-1, -2, 6))
            }
        }
        fill()
        Dlg.view(c, "Automation (${rules.size} rules)", box)
    }
}

class AutoReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pr = goAsync()
        Thread {
            try {
                Auto.fire(c)
            } catch (e: Exception) {
                Log.e("auto-receiver", e)
            } finally {
                pr.finish()
            }
        }.start()
    }
}
