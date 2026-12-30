package com.mission.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

interface Host {
    val act: Activity

    fun refresh()

    fun openChat(prefill: String? = null)

    fun openSettings(path: String? = null)

    fun openDrawer()

    fun toggleEdit()

    fun pickSystemWidget()
}

fun View.whileAttached(
    periodMs: Long,
    f: () -> Unit,
) {
    val h = Handler(Looper.getMainLooper())
    val r =
        object : Runnable {
            override fun run() {
                f()
                h.postDelayed(this, periodMs)
            }
        }
    addOnAttachStateChangeListener(
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                h.removeCallbacks(r)
                h.post(r)
            }

            override fun onViewDetachedFromWindow(v: View) {
                h.removeCallbacks(r)
            }
        },
    )
}

object Cards {
    class Meta(val title: String, val icon: String, val wide: Boolean = false, val h: Int = 220)

    val catalog =
        linkedMapOf(
            "header" to Meta("Clock and shortcuts", "clock", true, 110), "score" to Meta("Today's score (100)", "bolt", false, 330), "pace" to Meta("Prelims pace", "target", false, 260), "thinkers" to Meta("Philosophy thinkers", "book", false, 260), "notebook" to Meta("Notebook (Zite)", "note", false, 330), "countdown" to Meta("Exam countdown", "target", true, 230),
            "upcoming" to Meta("Upcoming (study)", "calendar", false, 240), "plan" to Meta("Today's plan", "checkc", false, 260),
            "water" to Meta("Water", "drop", false, 300), "weekly" to Meta("Weekly schedule", "layers", false, 260),
            "important" to Meta("Important", "bell", false, 150), "revision" to Meta("Revise today", "refresh", false, 160),
            "focus" to Meta("Focus and goal", "bolt", false, 240), "timer" to Meta("Study timer", "timer", false, 250),
            "history" to Meta("Study history", "chart", false, 300), "syl3d" to Meta("Prelims syllabus (3D)", "grid", false, 520),
            "prelims" to Meta("Prelims insight", "trend", false, 380),
            "mockstats" to Meta("Mock results", "target", false, 340), "zite" to Meta("Zite sync", "refresh", false, 150),
            "ai" to Meta("AI assistant", "sparkle", false, 200), "notes" to Meta("Notes", "note", false, 200),
            "usage" to Meta("Screen time", "clock", false, 260), "links" to Meta("Quick links", "link", false, 170),
            "nexttopic" to Meta("Next topics to study", "bolt", false, 260), "tools" to Meta("Tools", "sliders", false, 200),
            "targets" to Meta("Targets (5+)", "target", false, 260), "pyqmap" to Meta("PYQ by year and subject", "grid", false, 340),
            "heat" to Meta("Study streak calendar", "chart", false, 200), "weather" to Meta("Prayagraj sky and weather", "cloud", false, 300),
        )

    /** Saved layouts from older builds may still hold removed "wg_*" ids: they resolve to the real widget that replaced them. */
    private val LEGACY =
        mapOf(
            "wg_study_timer" to "timer", "wg_pomodoro" to "timer", "wg_stopwatch" to "timer", "wg_today_slots" to "plan", "wg_todo" to "plan",
            "wg_subject_hours" to "history", "wg_weekly_hours" to "history", "wg_streak" to "heat", "wg_next_topics" to "nexttopic",
            "wg_prelims_ring" to "syl3d", "wg_pyq_year" to "pyqmap", "wg_pyq_heatmap" to "pyqmap", "wg_mock_trend" to "mockstats",
            "wg_accuracy" to "prelims", "wg_target_countdown" to "targets", "wg_revision_due" to "revision", "wg_mistakes" to "revision",
            "wg_clock" to "header", "wg_date_hindi" to "header", "wg_sun" to "weather", "wg_moon" to "weather", "wg_weather" to "weather",
            "wg_forecast" to "weather", "wg_air" to "weather", "wg_exam" to "countdown", "wg_countdown" to "countdown", "wg_water" to "water",
            "wg_note" to "notes", "wg_calendar_agenda" to "upcoming", "wg_month" to "upcoming", "wg_focus_score" to "focus", "wg_screen" to "usage",
            "wg_topapps" to "usage", "wg_zite" to "zite", "wg_ai" to "ai", "wg_launch" to "links", "wg_workspace" to "links",
        )

    fun canon(id: String): String = if (id.startsWith("wg_")) LEGACY[id] ?: "tools" else id

    fun make(
        h: Host,
        id0: String,
    ): View? =
        try {
            val c = h.act
            val id = canon(id0)
            when (id) {
                "score" -> DayScore.card(h)
                "pace" -> PaceCard.card(h)
                "thinkers" -> Thinkers.card(h)
                "notebook" -> Notebook.card(h)
                "targets" -> Cards2.targets(h)
                "pyqmap" -> Cards2.pyqMap(h)
                "heat" -> Cards2.heat(h)
                "weather" -> Cards2.weather(h)
                "header" -> header(h)
                "countdown" -> countdown(c)
                "upcoming" -> upcoming(h)
                "plan" -> plan(h)
                "water" -> water(h)
                "weekly" -> weekly(h)
                "important" -> important(h)
                "revision" -> revision(h)
                "focus" -> focus(h)
                "timer" -> timer(h)
                "history" -> history(h)
                "syl3d" -> syl3d(h)
                "prelims" -> prelims(h)
                "mockstats" -> mockStats(h)
                "zite" -> ziteCard(h)
                "ai" -> if (Ai.chatEnabled()) aiCard(h) else null
                "notes" -> notes(h)
                "usage" -> usage(h)
                "links" -> links(h)
                "nexttopic" -> nextTopic(h)
                "tools" -> tools(h)
                else -> null
            }
        } catch (e: Throwable) {
            Log.e("card-$id0", e)
            errorCard(h.act, id0, e)
        }

    private fun errorCard(
        c: Context,
        id: String,
        e: Throwable,
    ): View =
        Card(c).apply {
            addView(c.text("Card '$id' could not load", 13f, 2, T.textAccent(T.danger)))
            addView(c.text(e.javaClass.simpleName + ": " + (e.message ?: ""), 11f, 0, T.text3), lp(-2, -2, 4))
        }

    private fun greeting(): String {
        val h = LocalTime.now(Repo.zone()).hour
        return when {
            h < 5 -> "Late night"
            h < 12 -> "Good morning"
            h < 17 -> "Good afternoon"
            h < 21 -> "Good evening"
            else -> "Wind down"
        }
    }

    private fun pct(f: Float) = "${(f * 100).toInt()}%"

    // ---------------- header ----------------
    private fun header(h: Host): View {
        val c = h.act
        val box = c.vbox()
        box.padDp(4, 6, 4, 4)
        val row = c.hbox()
        val style = if (FeatureRegistry.enabled("x43_clock_styles")) Store.s("clock_style", "classic") else "classic"
        val clock =
            c.text(
                "",
                when (style) {
                    "compact" -> 40f
                    "bold" -> 62f
                    else -> 56f
                },
                if (style == "bold") 3 else 0,
                T.text,
            ).tabular()
        clock.letterSpacing = if (style == "compact") 0f else -0.03f
        row.addView(clock)
        row.addView(c.flex())
        row.addView(c.iconBtn("search") { h.openDrawer() }, lpm(-2, -2, 0, 0, 8, 0))
        row.addView(c.iconBtn("sparkle", T.plum) { h.openChat() }, lpm(-2, -2, 0, 0, 8, 0))
        row.addView(c.iconBtn("sliders") { h.toggleEdit() }, lpm(-2, -2, 0, 0, 8, 0))
        row.addView(c.iconBtn("gear") { h.openSettings() })
        box.addView(row)
        val date = c.text("", 15f, 1, T.text2)
        box.addView(date, lp(-2, -2, 2))
        // glance line: the three numbers that matter at a glance
        val glance = c.text("", 12f, 1, T.text3)
        box.addView(glance, lp(-2, -2, 2))
        clock.tap(false) {
            try { c.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { c.toast("No clock app found") }
        }
        date.tap(false) {
            try {
                c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { c.toast("No calendar app found") }
        }
        if (Store.l("update_avail", 0L) > 0L) {
            box.addView(
                c.pill("New build ready - tap to install", "up", true, T.sage) { c.startActivity(Intent(c, SettingsActivity::class.java).putExtra("path", "about")) },
                lp(-2, -2, 6),
            )
        }
        box.whileAttached(15000) {
            val n = java.time.LocalDateTime.now(Repo.zone())
            clock.text = "%02d:%02d".format(n.hour, n.minute)
            val dateStyle = if (style == "compact") TextStyle.SHORT else TextStyle.FULL
            date.text = n.dayOfWeek.getDisplayName(dateStyle, Locale.ENGLISH) + ", " + n.dayOfMonth + " " + n.month.getDisplayName(dateStyle, Locale.ENGLISH) + "  -  " + greeting()
            try {
                val w = Weather.cached()
                val dleft = java.time.temporal.ChronoUnit.DAYS.between(n.toLocalDate(), Repo.examDate())
                glance.text =
                    "Studied " + fmtMins(Repo.minutesOn(n.toLocalDate())) + "  |  " + Repo.streak() + "d streak" +
                        (if (w != null) "  |  " + Math.round(w.temperatureC) + "\u00B0C" else "") + "  |  " + dleft + "d to exam"
            } catch (e: Exception) {
                glance.text = ""
            }
        }
        return box
    }

    // ---------------- countdown ----------------
    private fun countdown(c: Activity): View {
        val card = Card(c, 28)
        card.padDp(22, 20, 22, 20)
        card.addView(
            c.cardHeader(
                "target",
                Store.s("exam_name", "UPSC Prelims 2027"),
                T.terra,
                c.iconBtn("plus", T.text2, 32) { Exams.add(c) { } },
            ),
        )
        val days = c.text("", 58f, 3, T.text).tabular()
        val unit = c.text("days", 16f, 1, T.text3)
        val hms = c.text("", 20f, 2, T.text2).tabular()
        val r = c.hbox()
        r.gravity = Gravity.BOTTOM
        r.addView(days)
        r.addView(unit, lpm(-2, -2, 8, 0, 0, 10))
        card.addView(r, lp(-2, -2, 10))
        card.addView(hms, lp(-2, -2, 2))
        val d = Repo.examDate()
        card.addView(
            c.text(
                d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + ", " + d.dayOfMonth + " " + d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.year + "  -  Paper 1, 9:30 AM",
                12.5f,
                1,
                T.text3,
            ),
            lp(-2, -2, 6),
        )
        val today = LocalDate.now(Repo.zone())
        val z = Zite.data(c)
        val left = z.mocks.count { it.date?.isBefore(today) == false }
        val stats = c.hbox()
        card.addView(stats, lp(-1, -2, 14))

        fun stat(
            v: String,
            l: String,
            col: Int,
        ) {
            stats.addView(c.statBlock(v, l, col), LinearLayout.LayoutParams(0, -2, 1f))
        }
        val wk = java.time.temporal.ChronoUnit.WEEKS.between(today, d)
        stat("$wk", "weeks left", T.text)
        stat("$left", "mocks ahead", T.terra)
        stat("${Repo.streak()}d", "study streak", T.sage)
        stat(fmtMins(Repo.minutesOn(today)), "studied today", T.amber)
        // journey bar: how much of the final 365 days has elapsed (turns red inside the last 60 days)
        val daysLeft = java.time.temporal.ChronoUnit.DAYS.between(today, d).coerceAtLeast(0)
        val elapsed = (1f - daysLeft / 365f).coerceIn(0f, 1f)
        card.addView(GoalBar(c, elapsed, if (daysLeft <= 60) T.danger else T.terra, 6), lp(-1, T.dp(6), 12))
        card.addView(c.text("${(elapsed * 100).toInt()}% of the final year gone  -  $daysLeft days to go", 11f, 1, T.text3), lp(-2, -2, 4))
        // other exams (UPSC Mains, state PCS, mocks): tap + in the header to add one
        Exams.others().forEach { e ->
            val dl = Exams.daysLeft(e)
            val row = c.hbox()
            row.padDp(0, 8, 0, 0)
            row.addView(c.text(e.name, 13.5f, 2), lpm(0, -2, 0, 0, 0, 0, 1f))
            row.addView(c.text(e.date.dayOfMonth.toString() + " " + e.date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + e.date.year, 11.5f, 0, T.text3), lpm(-2, -2, 0, 0, 10, 0))
            row.addView(c.text(if (dl >= 0) "$dl d" else "done", 14f, 3, T.textAccent(if (dl in 0..14) T.danger else T.terra)).tabular())
            row.setOnClickListener {
                Dlg.choose(c, e.name, listOf("Change date", "Remove (needs reset password)")) { which ->
                    if (which == 0) Dlg.date(c, e.date) { d -> Store.update("exams", e.id) { it.put("date", d.toString()) } }
                    else ResetGate.verifyAndBackup(c) { Store.remove("exams", e.id) }
                }
            }
            card.addView(row, lp(-1, -2, 4))
        }
        card.addView(
            c.text("Main exam: tap the date in Settings > Exam to change. Tap + for more countdowns.", 10.5f, 0, T.text3),
            lp(-2, -2, 8),
        )
        card.whileAttached(1000) {
            val s = Repo.examSecondsLeft()
            days.text = (s / 86400).toString()
            hms.text = "%dh %02dm %02ds".format(s % 86400 / 3600, s % 3600 / 60, s % 60)
        }
        return card
    }

    // ---------------- upcoming ----------------
    private fun upcoming(h: Host): View {
        val c = h.act
        val card = Card(c)
        card.addView(c.cardHeader("calendar", "Upcoming", T.plum, c.iconBtn("plus", T.text2, 32) { Dlg.addEvent(c) }))
        val items = Upcoming.items(c, 14)
        if (items.isEmpty()) card.addView(c.emptyNote("No tests or study events ahead"), lp(-2, -2, 6))

        fun row(u: Up): View =
            c.hbox().apply {
                padDp(0, 9, 0, 9)
                addView(View(c).apply { background = T.round(u.color, 5) }, LinearLayout.LayoutParams(T.dp(8), T.dp(8)))
                val col = c.vbox()
                col.addView(c.text(u.title, 13.5f, 2, T.text, 1))
                if (u.sub.isNotBlank()) col.addView(c.text(u.sub, 11.5f, 0, T.text3, 1), lp(-2, -2, 1))
                addView(col, lpm(0, -2, 12, 0, 8, 0, 1f))
                addView(
                    c.text(
                        Upcoming.label(u.date).substringBefore(" - ") + if (u.time.isNotBlank()) " ${u.time}" else "",
                        11.5f,
                        1,
                        if (u.date == LocalDate.now(Repo.zone())) T.textAccent(T.terra) else T.text2,
                    ),
                )
                tap(false) {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(Repo.zone()), u.date)
                    val whenTxt = if (days == 0L) "Today" else if (days == 1L) "Tomorrow" else if (days > 1) "In $days days" else "${-days} days ago"
                    Dlg.choose(c, u.title, listOf("$whenTxt  -  " + Upcoming.label(u.date).substringBefore(" - ") + (if (u.time.isNotBlank()) "  " + u.time else "") + (if (u.sub.isNotBlank()) "\n" + u.sub else ""), "Add to plan for that day", "Open study timer for this")) { w ->
                        when (w) {
                            1 -> { Repo.addTask(u.title, u.date, u.time); c.toast("Added to plan"); Store.changed() }
                            2 -> { TimerState.start(u.title.take(24), null, u.sub.take(40)); TimerService.start(c) }
                        }
                    }
                }
            }
        items.take(4).forEachIndexed { i, u -> card.addView(row(u), lp(-1, -2, if (i == 0) 6 else 0)) }
        if (items.size > 4) {
            card.addView(
                Collapsible(c, "${items.size - 4} more", "", false, "up_more") {
                    items.drop(4).forEach { addView(row(it)) }
                },
            )
        }
        return card
    }

    // ---------------- plan ----------------
    private fun plan(h: Host): View {
        val c = h.act
        val card = Card(c)
        val today = LocalDate.now(Repo.zone())
        val ts = Repo.tasksFor(today)
        val done = ts.count { it.optBoolean("done") }
        card.addView(c.cardHeader("checkc", "Today's plan", T.sage, c.text("$done/${ts.size}", 12.5f, 2, T.text3)))

        fun row(t: JSONObject): View =
            c.hbox().apply {
                padDp(0, 8, 0, 8)
                val ic =
                    IconView(c, if (t.optBoolean("done")) "checkc" else "circle", if (t.optBoolean("done")) T.sage else T.text3, 22, 1.8f)
                addView(ic)
                addView(
                    c.text(t.optString("text"), 14f, 1, if (t.optBoolean("done")) T.text3 else T.text).apply {
                        if (t.optBoolean("done")) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                    },
                    lpm(0, -2, 10, 0, 0, 0, 1f),
                )
                if (t.optString("time").isNotBlank()) addView(c.text(t.optString("time"), 11.5f, 1, T.text3))
                tap { Repo.toggleTask(t.optString("id")) }
                setOnLongClickListener {
                    Dlg.choose(c, t.optString("text"), listOf("Edit text", "Move to tomorrow", "Delete")) { i ->
                        when (i) {
                            0 -> Dlg.input(c, "Edit task", "Task", t.optString("text"), false, false, "Save") { s ->
                                if (s.isNotBlank()) Store.update("tasks", t.optString("id")) { o -> o.put("text", s.trim()) }
                            }
                            1 -> Store.update("tasks", t.optString("id")) { o -> o.put("date", today.plusDays(1).toString()) }
                            else -> Store.remove("tasks", t.optString("id"))
                        }
                    }
                    true
                }
            }
        if (ts.isNotEmpty()) card.addView(GoalBar(c, done.toFloat() / ts.size, if (done == ts.size) T.sage else T.accent), lp(-1, T.dp(14), 6))
        if (ts.isEmpty()) card.addView(c.emptyNote("Nothing planned. Add the first task."), lp(-2, -2, 4))
        if (ts.isNotEmpty() && done == ts.size) {
            card.addView(c.text("All $done tasks done. Plan tomorrow or take a proper break.", 12.5f, 2, T.textAccent(T.sage)), lp(-2, -2, 6))
        } else if (ts.isNotEmpty()) {
            card.addView(c.text("${ts.size - done} left. Start with: ${ts.first { !it.optBoolean("done") }.optString("text").take(40)}", 12f, 1, T.text2), lp(-2, -2, 6))
        }
        ts.take(5).forEachIndexed { i, t -> card.addView(row(t), lp(-1, -2, if (i == 0) 6 else 0)) }
        if (ts.size > 5) {
            card.addView(
                Collapsible(c, "${ts.size - 5} more tasks", "", false, "plan_more") {
                    ts.drop(5).forEach { addView(row(it)) }
                },
            )
        }
        if (ts.any { !it.optBoolean("done") }) {
            card.addView(
                c.pill("Move undone to tomorrow", "chev", false) {
                    val n = Repo.carryOver()
                    c.toast("$n tasks moved")
                },
                lp(-2, -2, 6),
            )
        }
        val due = Repo.revisionsDue()
        if (due.isNotEmpty() && ts.none { it.optString("text").startsWith("Revise: ") }) {
            card.addView(
                c.pill("Add ${due.size} revisions to today's plan", "refresh", false, T.rose) {
                    due.take(8).forEach { r -> Repo.addTask("Revise: " + r.optString("topic")) }
                },
                lp(-2, -2, 6),
            )
        }
        card.addView(c.text("Tap to tick, hold to edit, move or delete", 10.5f, 0, T.text3), lp(-2, -2, 6))
        val e = Dlg.field(c, "Add task for today")
        e.setSingleLine()
        e.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        e.setOnEditorActionListener {
                _,
                _,
                _,
            ->
            val s = e.text.toString().trim()
            if (s.isNotEmpty()) {
                Repo.addTask(s)
                e.setText("")
            }
            true
        }
        card.addView(e, lp(-1, -2, 8))
        return card
    }

    // ---------------- water ----------------
    private fun water(h: Host): View {
        val c = h.act
        val card = Card(c)
        val have = Repo.waterToday()
        val goal = Water.goal()
        card.addView(
            c.cardHeader(
                "drop",
                "Water",
                T.teal,
                c.text(
                    if (Water.pending()) "reminder active" else "streak ${Water.streak()}d",
                    11.5f,
                    2,
                    if (Water.pending()) T.textAccent(T.terra) else T.text3,
                ),
            ),
        )
        val top = c.hbox()
        top.addView(
            Ring(c, have.toFloat() / goal, T.teal, "${have * 100 / goal}%", "$have ml"),
            LinearLayout.LayoutParams(T.dp(112), T.dp(112)),
        )
        val side = c.vbox()
        side.addView(
            c.text("$have / $goal ml", 18f, 3).tabular().apply {
                tap(false) {
                    Dlg.input(c, "Daily water goal (ml)", "500 - 8000", "$goal", true, false, "Save") { s ->
                        s.toIntOrNull()?.let { if (it in 500..8000) Store.put("water_goal", it) }
                    }
                }
            },
        )
        if (have < goal) {
            side.addView(
                c.text("${goal - have} ml left, about ${((goal - have) + 249) / 250} glasses", 11.5f, 1, T.text2),
                lp(-2, -2, 2),
            )
        }
        val b = Water.behind()
        side.addView(
            c.text(
                if (have >= goal) {
                    "Goal reached today"
                } else if (b > 0) {
                    "$b ml behind pace"
                } else {
                    "On pace"
                },
                12.5f,
                1,
                T.textAccent(if (b > 0 && have < goal) T.terra else T.sage),
            ),
            lp(-2, -2, 3),
        )
        side.addView(
            c.text(
                "Reminders %02d:%02d - %02d:%02d IST, every %d min".format(
                    Water.startTime().hour,
                    Water.startTime().minute,
                    Water.endTime().hour,
                    Water.endTime().minute,
                    Water.interval(),
                ),
                11.5f,
                0,
                T.text3,
            ),
            lp(-2, -2, 3),
        )
        top.addView(side, lpm(0, -2, 16, 0, 0, 0, 1f))
        card.addView(top, lp(-1, -2, 10))
        val cups = Water.cups()
        val chips = c.hbox()
        cups.take(4).forEach {
                ml ->
            chips.addView(
                c.pill("+$ml", "drop", ml == cups.getOrElse(1) { 250 }, T.teal) { Water.logFromAction(c, ml) },
                lpm(-2, -2, 0, 0, 8, 0),
            )
        }
        chips.addView(
            c.pill("Custom", null, false) {
                Dlg.input(c, "Add water (ml)", "e.g. 400", "", true, false, "Add") { s ->
                    s.toIntOrNull()?.let {
                        if (it in 10..3000) Water.logFromAction(c, it)
                    }
                }
            },
            lpm(-2, -2, 0, 0, 8, 0),
        )
        val last = Water.todayEntries().firstOrNull()
        if (last != null) {
            chips.addView(
                c.pill("Undo ${last.optInt("ml")}", "undo", false, T.rose) {
                    Water.remove(last.optString("id"))
                    c.toast("Removed ${last.optInt("ml")} ml")
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
        }
        card.addView(c.chipRow(chips), lp(-1, -2, 12))
        run {
            val hs = Water.history(7)
            val avg = hs.sumOf { it.second } / hs.size.coerceAtLeast(1)
            val hit = hs.count { it.second >= goal }
            val best = hs.maxByOrNull { it.second }
            val facts = c.hbox()
            facts.addView(PyqUi.chip(c, "7d avg $avg ml", T.teal, true))
            facts.addView(PyqUi.chip(c, "$hit/${hs.size} goal days", if (hit >= 5) T.sage else T.amber, true), lpm(-2, -2, 6, 0, 0, 0))
            if (best != null && best.second > 0) facts.addView(PyqUi.chip(c, "Best ${best.second} ml", T.slate, true), lpm(-2, -2, 6, 0, 0, 0))
            card.addView(c.chipRow(facts), lp(-1, -2, 8))
        }
        card.addView(
            Collapsible(c, "Today's log", "${Water.todayEntries().size} entries", false, "water_log") {
                val es = Water.todayEntries()
                if (es.isEmpty()) addView(c.emptyNote("No water logged yet"))
                es.forEach {
                        e ->
                    addView(
                        c.hbox().apply {
                            padDp(0, 7, 0, 7)
                            addView(
                                c.text(
                                    java.time.Instant.ofEpochMilli(e.optLong("t")).atZone(Repo.zone()).toLocalTime().let {
                                        "%02d:%02d".format(it.hour, it.minute)
                                    },
                                    12.5f,
                                    1,
                                    T.text3,
                                ).tabular(),
                            )
                            addView(c.text("${e.optInt("ml")} ml", 14f, 2), lpm(0, -2, 14, 0, 0, 0, 1f))
                            addView(c.text("tap to remove", 10.5f, 0, T.text3))
                            tap(false) {
                                Dlg.confirm(c, "Remove this entry?", "${e.optInt("ml")} ml will be taken out of today's total.", "Remove") {
                                    Water.remove(e.optString("id"))
                                }
                            }
                        },
                    )
                }
            },
        )
        card.addView(
            Collapsible(c, "Last 7 days", "", false, "water_hist") {
                val hs = Water.history(7)
                addView(
                    StackBars(
                        c,
                        hs.map {
                            it.first.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(2)
                        },
                        hs.map {
                            listOf(
                                (if (it.second >= goal) T.teal else T.lighten(T.teal, 0.35f)) to it.second / 1000f,
                            )
                        },
                        "L",
                    ).apply { heightDp = 130 },
                )
            },
        )
        return card
    }

    // ---------------- weekly schedule ----------------
    private fun weekly(h: Host): View {
        val c = h.act
        val card = Card(c)
        val today = LocalDate.now(Repo.zone()).dayOfWeek.value
        card.addView(c.cardHeader("layers", "Weekly schedule", T.slate, c.iconBtn("plus", T.text2, 32) { slotDialog(c) }))
        val now = LocalTime.now(Repo.zone()).let { "%02d:%02d".format(it.hour, it.minute) }

        fun slot(
            s: JSONObject,
            hl: Boolean,
        ): View =
            c.hbox().apply {
                padDp(0, 8, 0, 8)
                val on = hl && now >= s.optString("start") && now < s.optString("end")
                addView(
                    c.text(s.optString("start") + "\n" + s.optString("end"), 11f, 1, if (on) T.textAccent(T.sage) else T.text3).tabular(),
                    LinearLayout.LayoutParams(T.dp(44), -2),
                )
                addView(
                    View(c).apply {
                        background = T.round(T.subjectColor(s.optString("subject", s.optString("title"))), 3)
                    },
                    LinearLayout.LayoutParams(T.dp(4), T.dp(30)),
                )
                val col = c.vbox()
                col.addView(c.text(s.optString("title"), 14f, 2, T.text, 1))
                if (s.optString("subject").isNotBlank()) col.addView(c.text(s.optString("subject"), 11.5f, 0, T.text3), lp(-2, -2, 1))
                addView(col, lpm(0, -2, 12, 0, 0, 0, 1f))
                if (on) addView(c.text("now", 11f, 3, T.textAccent(T.sage)))
                if (hl && now >= s.optString("end")) alpha = 0.5f
                if (hl) {
                    tap(false) {
                        Dlg.confirm(c, "Start timer", "Start the study timer for \"" + s.optString("title") + "\" now?", "Start") {
                            TimerState.start(s.optString("subject", s.optString("title")).take(24), null, s.optString("title").take(40))
                            TimerService.start(c)
                            h.refresh()
                        }
                    }
                }
            }
        val t = Repo.scheduleFor(today)
        // header line: what is on now, or how long until the next block
        run {
            fun mins(x: String) = x.substringBefore(":").toInt() * 60 + x.substringAfter(":").toInt()
            val nowM = mins(now)
            val cur = t.firstOrNull { now >= it.optString("start") && now < it.optString("end") }
            val nxt = t.firstOrNull { it.optString("start") > now }
            val line =
                when {
                    cur != null -> "Now: " + cur.optString("title") + "  -  " + (mins(cur.optString("end")) - nowM) + " min left"
                    nxt != null -> "Next: " + nxt.optString("title") + " in " + (mins(nxt.optString("start")) - nowM) + " min"
                    t.isNotEmpty() -> "All blocks for today are over"
                    else -> ""
                }
            if (line.isNotBlank()) card.addView(c.text(line, 11.5f, 1, T.textAccent(T.sage)), lp(-2, -2, 4))
            if (cur != null) {
                val total = (mins(cur.optString("end")) - mins(cur.optString("start"))).coerceAtLeast(1)
                card.addView(GoalBar(c, ((nowM - mins(cur.optString("start"))).toFloat() / total).coerceIn(0f, 1f), T.sage, 5), lp(-1, T.dp(5), 4))
            }
        }
        if (t.isEmpty()) {
            card.addView(c.emptyNote("No blocks today."), lp(-2, -2, 4))
            card.addView(c.pill("Use a balanced template", "sparkle", false) { template(c) }, lp(-2, -2, 6))
        }
        t.forEachIndexed { i, s -> card.addView(slot(s, true), lp(-1, -2, if (i == 0) 6 else 0)) }
        card.addView(
            Collapsible(c, "Full week", "", false, "week_full") {
                for (d in 1..7) {
                    addView(
                        c.text(
                            java.time.DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                            12f,
                            3,
                            if (d == today) T.textAccent(T.sage) else T.text2,
                        ),
                        lp(-2, -2, 8),
                    )
                    val l = Repo.scheduleFor(d)
                    if (l.isEmpty()) addView(c.emptyNote("free")) else l.forEach { addView(slot(it, false)) }
                }
            },
        )
        return card
    }

    fun template(c: Activity) {
        val blocks =
            listOf(
                Triple("06:00", "08:00", "Prelims GS block") to "Polity & Governance",
                Triple("09:00", "12:00", "Deep study: weak subject") to "Economy & Finance",
                Triple("14:30", "17:00", "Optional: Philosophy") to "Philosophy",
                Triple("17:30", "19:00", "Current affairs and PYQ practice") to "Current Affairs",
                Triple("21:00", "22:00", "Revision and answer writing") to "Revision",
            )
        for (d in 1..7) blocks.forEach {
                (t, s) ->
            Store.add("schedule", obj("dow" to d, "start" to t.first, "end" to t.second, "title" to t.third, "subject" to s))
        }
        c.toast("Template added - long-press a block to delete")
    }

    fun slotDialog(c: Activity) {
        val box = c.vbox()
        val t = Dlg.field(c, "Title (e.g. Polity revision)")
        box.addView(t)
        var dow = LocalDate.now(Repo.zone()).dayOfWeek.value
        var st = "09:00"
        var en = "11:00"
        val subj = Dlg.field(c, "Subject (optional)")
        box.addView(subj, lp(-1, -2, 8))
        val d = c.pill("Day: " + java.time.DayOfWeek.of(dow).getDisplayName(TextStyle.SHORT, Locale.ENGLISH), "calendar") { }
        val s = c.pill("Start: $st", "clock") { }
        val e = c.pill("End: $en", "clock") { }
        box.addView(d, lp(-2, -2, 10))
        box.addView(s, lp(-2, -2, 8))
        box.addView(e, lp(-2, -2, 8))
        (d.getChildAt(2) as TextView).let {
                tv ->
            d.setOnClickListener {
                Dlg.choose(c, "Day", (1..7).map { java.time.DayOfWeek.of(it).getDisplayName(TextStyle.FULL, Locale.ENGLISH) }) { i ->
                    dow = i + 1
                    tv.text = "Day: " + java.time.DayOfWeek.of(dow).getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                }
            }
        }
        (s.getChildAt(2) as TextView).let { tv ->
            s.setOnClickListener {
                Dlg.time(c) { x ->
                    st = x
                    tv.text = "Start: $x"
                }
            }
        }
        (e.getChildAt(2) as TextView).let { tv ->
            e.setOnClickListener {
                Dlg.time(c) { x ->
                    en = x
                    tv.text = "End: $x"
                }
            }
        }
        Dlg.view(c, "New schedule block", box, "Add") {
            if (t.text.isNotBlank()) {
                Store.add(
                    "schedule",
                    obj(
                        "dow" to dow,
                        "start" to st,
                        "end" to en,
                        "title" to t.text.toString().trim(),
                        "subject" to subj.text.toString().trim(),
                    ),
                )
            }
        }
    }

    // ---------------- important / revision ----------------
    private fun important(h: Host): View {
        val c = h.act
        val card = Card(c)
        card.addView(c.cardHeader("bell", "Important", T.amber))
        val items = Store.rows("important").sortedByDescending { it.optLong("t") }.take(3)
        val enabled =
            try {
                Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")?.contains(c.packageName) == true
            } catch (
                e: Exception,
            ) {
                false
            }
        if (!enabled) {
            card.addView(
                c.pill("Allow notification access", "bell", true, T.amber) {
                    try {
                        c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    } catch (e: Exception) { Log.e("cards", e) }
                },
                lp(-2, -2, 8),
            )
        } else if (items.isEmpty()) {
            card.addView(c.emptyNote("Nothing important right now"), lp(-2, -2, 4))
        }
        items.forEach {
                n ->
            card.addView(
                c.vbox().apply {
                    padDp(0, 7, 0, 7)
                    val ago = ((System.currentTimeMillis() - n.optLong("t")) / 60000).coerceAtLeast(0)
                    val agoS = if (ago < 60) "${ago}m ago" else if (ago < 1440) "${ago / 60}h ago" else "${ago / 1440}d ago"
                    addView(c.text(n.optString("title"), 13.5f, 2, T.text, 1))
                    addView(c.text(n.optString("text") + "  ·  " + agoS, 12f, 0, T.text2, 1), lp(-2, -2, 1))
                    tap { Dlg.info(c, n.optString("title"), n.optString("text").ifBlank { "No more detail" }) }
                    setOnLongClickListener {
                        Dlg.choose(c, n.optString("title"), listOf("Add to today's plan", "Dismiss")) { i ->
                            if (i == 0) { Repo.addTask(n.optString("title").take(120)); c.toast("Added to plan") } else Store.remove("important", n.optString("id"))
                        }
                        true
                    }
                },
            )
        }
        val m = Store.rows("muted").size
        card.addView(c.text("$m distracting alerts muted (saved, not deleted)", 11.5f, 0, T.text3), lp(-2, -2, 8))
        if (items.isNotEmpty()) card.addView(c.text("Tap to read, hold to add to plan or dismiss", 10.5f, 0, T.text3), lp(-2, -2, 2))
        if (items.isNotEmpty()) {
            card.addView(
                c.pill("Clear all", "undo", false, T.rose) {
                    Store.rows("important").forEach { r -> Store.remove("important", r.optString("id")) }
                },
                lp(-2, -2, 6),
            )
        }
        return card
    }

    private fun revision(h: Host): View {
        val c = h.act
        val card = Card(c)
        val due = Repo.revisionsDue()
        card.addView(
            c.cardHeader(
                "refresh",
                if (due.isEmpty()) "Revise today" else "Revise today (${due.size})",
                T.rose,
                c.iconBtn("plus", T.text2, 32) {
                    Dlg.input(c, "Topic to revise", "e.g. Fundamental Rights") { if (it.isNotBlank()) Repo.addRevision(it) }
                },
            ),
        )
        val sorted = due.sortedByDescending { Repo.overdue(it) }
        if (sorted.isEmpty()) card.addView(c.emptyNote("Nothing due today"), lp(-2, -2, 4))
        sorted.take(5).forEach { r ->
            val od = Repo.overdue(r)
            val col = if (od > 2) T.danger else if (od > 0) T.amber else T.sage
            val key = r.optString("key")
            val sc = if (key.isNotBlank()) Pyq.colorOf(key.substringBefore('|')) else T.text
            card.addView(
                c.hbox().apply {
                    padDp(0, 8, 0, 8)
                    addView(c.text(r.optString("topic"), 14f, 1, T.textAccent(sc), 2), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(PyqUi.chip(c, if (od == 0) "today" else "$od d late", col, true), lpm(-2, -2, 8, 0, 6, 0))
                    addView(c.text("R${r.optInt("round") + 1}", 11f, 2, T.text3), lpm(-2, -2, 0, 0, 8, 0))
                    addView(c.pill("Done", "check", true, T.sage) { Repo.reviseDone(r.optString("id")) })
                    if (key.isNotBlank()) tap(false) { PyqUi.detail(h.act, key) }
                    setOnLongClickListener {
                        Dlg.choose(c, r.optString("topic"), listOf("Add to today's plan", "Remove from revision")) { i ->
                            if (i == 0) { Repo.addTask("Revise: " + r.optString("topic")); c.toast("Added to plan") } else Store.remove("revisions", r.optString("id"))
                        }
                        true
                    }
                },
                lp(-1, -2, 2),
            )
        }
        if (sorted.size > 5) card.addView(c.text("+${sorted.size - 5} more due", 12f, 1, T.text3), lp(-2, -2, 4))
        val soon = Repo.revisionsSoon(7)
        card.addView(c.text(if (soon > 0) "$soon more fall due in the next 7 days. Schedule: 1, 3, 7, 21, 60 days." else "Schedule: 1, 3, 7, 21 and 60 days after you complete a topic.", 10.5f, 0, T.text3), lp(-2, -2, 6))
        return card
    }

    // ---------------- focus + goal ----------------
    private fun focus(h: Host): View {
        val c = h.act
        val card = Card(c)
        val goalMin = Store.i("study_goal_min", 360)
        val done = Repo.minutesOn(LocalDate.now(Repo.zone())) + (if (TimerState.active()) (TimerState.phaseMs() / 60000).toInt() else 0)
        card.addView(c.cardHeader("bolt", "Focus", T.gold, c.text(if (Focus.active()) "locked" else "", 11.5f, 3, T.textAccent(T.terra))))
        val top = c.hbox()
        top.addView(
            Ring(c, done.toFloat() / goalMin, T.gold, fmtMins(done), "of ${fmtMins(goalMin)}").apply {
                tap {
                    Dlg.input(c, "Daily study goal (minutes)", "e.g. 420", goalMin.toString(), true) { v ->
                        v.toIntOrNull()?.let {
                            Store.put("study_goal_min", it.coerceIn(30, 1000))
                            h.refresh()
                        }
                    }
                }
            },
            LinearLayout.LayoutParams(T.dp(100), T.dp(100)),
        )
        val col = c.vbox()
        col.addView(c.statBlock("${Repo.streak()} days", "study streak", T.text))
        col.addView(c.statBlock(fmtMins(Repo.weekMinutes()), "this week", T.text), lp(-2, -2, 10))
        // linked to the daily score: tap to open its history
        val sc = try { DayScore.compute(c).total } catch (e: Exception) { -1 }
        if (sc >= 0) col.addView(PyqUi.chip(c, DayScore.grade(sc).second + "  Score $sc", DayScore.grade(sc).third, true).apply { tap(false) { DayScore.historyDialog(h.act) } }, lp(-2, -2, 10))
        top.addView(col, lpm(0, -2, 18, 0, 0, 0, 1f))
        card.addView(top, lp(-1, -2, 10))
        if (Focus.active()) {
            val t = c.text("", 20f, 3, T.textAccent(T.terra)).tabular()
            card.addView(t, lp(-2, -2, 10))
            card.addView(c.text("Apps are locked until the session ends. Water and calls still work.", 11.5f, 0, T.text3), lp(-2, -2, 4))
            card.whileAttached(1000) {
                val s = Focus.left()
                t.text = "%d:%02d left".format(s / 60, s % 60)
                if (s == 0L) h.refresh()
            }
        } else {
            val r = c.hbox()
            listOf(25, 50, 90).forEach {
                    m ->
                r.addView(
                    c.pill("$m min", "bolt", m == 50, T.gold) {
                        Dlg.confirm(
                            c,
                            "Start $m min focus?",
                            "The app drawer stays locked and distractions are muted. You cannot cancel early.",
                            "Start",
                        ) {
                            Focus.start(c, m, TimerState.subject())
                            h.refresh()
                        }
                    },
                    lpm(-2, -2, 0, 0, 8, 0),
                )
            }
            r.addView(
                c.pill("Custom", "plus", false, T.gold) {
                    Dlg.input(c, "Focus minutes (10-180)", "e.g. 60", "60", true) { v ->
                        v.toIntOrNull()?.coerceIn(10, 180)?.let { m ->
                            Focus.start(c, m, TimerState.subject())
                            h.refresh()
                        }
                    }
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
            card.addView(c.chipRow(r), lp(-1, -2, 12))
            val left = (goalMin - done).coerceAtLeast(0)
            card.addView(c.text(if (left == 0) "Daily goal reached" else "${fmtMins(left)} to reach today's goal", 11.5f, 1, T.text3), lp(-2, -2, 8))
        }
        return card
    }

    // ---------------- timer ----------------
    private var timerIntroAt = 0L

    private fun timer(h: Host): View {
        val c = h.act
        val card = Card(c)
        card.addView(c.cardHeader("timer", "Study timer", T.teal))
        val subjects =
            (
                Zite.data(c).syl.map {
                    Syl.short(it.name)
                } + listOf("Philosophy", "Mains writing", "Current Affairs", "Revision", "General")
            ).distinct()
        var subj = TimerState.subject()
        // Glass display: time, status dot and goal in one compact dark panel (high contrast on any wallpaper)
        val panel = c.vbox()
        panel.padDp(14, 11, 14, 11)
        panel.background =
            android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF3B3835.toInt(), 0xFF1E1D1B.toInt())).apply {
                cornerRadius = T.dpf(16f)
                setStroke(maxOf(1, T.dp(1) / 2), 0x38FFFFFF)
            }
        panel.elevation = T.dp(5).toFloat()
        val top = c.hbox()
        top.gravity = android.view.Gravity.CENTER_VERTICAL
        val dotV = View(c)
        top.addView(dotV, LinearLayout.LayoutParams(T.dp(9), T.dp(9)).apply { marginEnd = T.dp(10) })
        val state = c.text("", 28f, 3, 0xFFF8F5F0.toInt()).tabular()
        top.addView(state, LinearLayout.LayoutParams(0, -2, 1f))
        val stat = c.text("", 11f, 2, 0xFFC9C3BA.toInt(), 1)
        stat.gravity = android.view.Gravity.END
        top.addView(stat, LinearLayout.LayoutParams(-2, -2))
        panel.addView(top)
        card.addView(panel, lp(-1, -2, 8))
        var pulse: android.animation.ObjectAnimator? = null
        fun paintState() {
            val s = TimerState.phaseMs() / 1000
            state.text = if (TimerState.active()) (if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)) else "Ready"
            stat.text =
                if (!TimerState.active()) "Tap Start" else if (!TimerState.running()) "Paused  |  " + TimerState.subject()
                else TimerState.subject() + (TimerState.topic().takeIf { it.isNotBlank() }?.let { "  |  $it" } ?: "")
            val col = if (!TimerState.active()) 0xFF8F8A82.toInt() else if (!TimerState.running()) 0xFFE0A030.toInt() else if (TimerState.phase() == "work") 0xFF4CAF7A.toInt() else 0xFFE0A030.toInt()
            dotV.background = T.round(col, 5)
            if (TimerState.running() && dotV.isAttachedToWindow) {
                // only animate while attached: an infinite animator on a view that is never attached (or already discarded) leaks the whole activity
                if (pulse?.isRunning != true) {
                    pulse = android.animation.ObjectAnimator.ofFloat(dotV, View.ALPHA, 1f, 0.3f).apply {
                        duration = 850
                        repeatMode = android.animation.ValueAnimator.REVERSE
                        repeatCount = android.animation.ValueAnimator.INFINITE
                        start()
                    }
                }
            } else {
                pulse?.cancel()
                dotV.alpha = 1f
            }
        }
        paintState()
        card.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { paintState() }

                override fun onViewDetachedFromWindow(v: View) { pulse?.cancel() }
            },
        )
        run {
            val goal = Store.i("study_goal_min", 360).coerceAtLeast(30)
            val today = Targets.today()
            val done = Repo.minutesOn(today) + (if (TimerState.active()) (TimerState.phaseMs() / 60000).toInt() else 0)
            val frac = done.toFloat() / goal
            val best = DayScore.sessionsOn(today).maxOfOrNull { it.optInt("mins") } ?: 0
            val goalTxt = c.text("", 11.5f, 2, 0xFFD8D2C9.toInt())
            val goalBar = GoalBar(c, frac, if (frac >= 1f) 0xFF4CAF7A.toInt() else 0xFF4FB8C4.toInt(), 8)
            fun paintGoal() {
                val dn = Repo.minutesOn(Targets.today()) + (if (TimerState.active()) (TimerState.phaseMs() / 60000).toInt() else 0)
                val fr = dn.toFloat() / goal
                goalTxt.text = "Today ${fmtMins(dn)} of ${fmtMins(goal)}  -  ${(fr * 100).toInt().coerceAtMost(999)}%"
                goalTxt.setTextColor(if (fr >= 1f) 0xFF7FD3A0.toInt() else 0xFFD8D2C9.toInt())
                goalBar.update(fr, if (fr >= 1f) 0xFF4CAF7A.toInt() else 0xFF4FB8C4.toInt())
            }
            goalTxt.text = "Today ${fmtMins(done)} of ${fmtMins(goal)}  -  ${(frac * 100).toInt().coerceAtMost(999)}%"
            panel.addView(goalTxt, lp(-2, -2, 8))
            panel.addView(goalBar, lp(-1, T.dp(8), 5))
            card.whileAttached(15_000L) { paintGoal() }
            val facts = c.hbox()
            facts.addView(PyqUi.chip(c, "Streak ${Repo.streak()} d", T.amber, true))
            facts.addView(PyqUi.chip(c, "Best session ${fmtMins(best)}", T.teal, true), lpm(-2, -2, 6, 0, 0, 0))
            val left = (goal - done).coerceAtLeast(0)
            facts.addView(PyqUi.chip(c, if (left == 0) "Goal done" else "${fmtMins(left)} to goal", if (left == 0) T.sage else T.rose, true), lpm(-2, -2, 6, 0, 0, 0))
            card.addView(c.chipRow(facts), lp(-1, -2, 8))
            val auto = c.hbox()
            fun flag(label: String, key: String, def: Boolean) {
                auto.addView(
                    c.pill(label, null, Store.b(key, def), T.teal) {
                        Store.put(key, !Store.b(key, def))
                        h.refresh()
                    },
                    lpm(-2, -2, 0, 0, 8, 0),
                )
            }
            flag("Hour alerts", "timer_milestones", true)
            flag("Goal alert", "timer_goal_alert", true)
            flag("Study mode home", "study_mode_home", true)
            card.addView(c.text("Automation", 11f, 3, T.text3), lp(-2, -2, 6))
            card.addView(c.chipRow(auto), lp(-1, -2, 4))
            val gd = c.hbox()
            fun gflag(label: String, key: String) {
                gd.addView(c.pill(label, null, Store.b(key, true), T.sage) { Store.put(key, !Store.b(key, true)); h.refresh() }, lpm(-2, -2, 0, 0, 8, 0))
            }
            gflag("Study guard", "guard_on")
            gflag("Strict study only", "guard_strict")
            gflag("AI check", "guard_ai")
            gd.addView(c.pill("Go home on 3rd strike", null, Store.b("guard_close", false), T.sage) { Store.put("guard_close", !Store.b("guard_close", false)); h.refresh() }, lpm(-2, -2, 0, 0, 8, 0))
            gd.addView(
                c.pill("Waste limit ${StudyGuard.limitMin()}m", null, false, T.rose) {
                    Dlg.input(c, "Stop timer after this many minutes of time-waste (2-60)", "6", StudyGuard.limitMin().toString(), true) { v ->
                        v.toIntOrNull()?.let { Store.put("guard_limit_min", it.coerceIn(2, 60)); h.refresh() }
                    }
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
            card.addView(c.text("Strict: the timer runs only on study videos, study apps and this launcher. Songs/entertainment: that video is paused (YouTube stays open). Unknown videos and the feed pause the timer; tap the tick in the timer pill to count a video as study. Synced to Zite 'Study Timer Log'.", 10.5f, 0, T.text3), lp(-2, -2, 6))
            card.addView(c.chipRow(gd), lp(-1, -2, 4))
        }
        if (!TimerState.active()) {
            val chips = c.hbox()
            subjects.forEach {
                    s ->
                chips.addView(
                    c.pill(s, null, s == subj, T.subjectColor(s)) {
                        subj = s
                        Store.put("timer_subject", s)
                        h.refresh()
                    },
                    lpm(-2, -2, 0, 0, 8, 0),
                )
            }
            card.addView(c.chipRow(chips), lp(-1, -2, 10))
            card.addView(
                Segmented(
                    c,
                    listOf("Stopwatch", "Pomodoro ${TimerState.workMin()}/${TimerState.breakMin()}"),
                    if (TimerState.mode() == "pomo") 1 else 0,
                ) {
                    Store.put("timer_mode", if (it == 1) "pomo" else "stopwatch")
                },
                lp(-2, -2, 10),
            )
            card.addView(
                c.pill("Start " + TimerState.subject(), "play", true, T.teal) {
                    if (!c.canOverlay()) {
                        Dlg.confirm(
                            c,
                            "Allow floating timer",
                            "Display over other apps is needed for the floating timer. The timer still runs in a notification without it.",
                            "Open settings",
                        ) {
                            c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
                        }
                    }
                    TimerState.start(TimerState.subject(), TimerState.mode())
                    TimerService.start(c)
                    h.refresh()
                },
                lp(-2, -2, 10),
            )
        } else {
            val r = c.hbox()
            r.addView(
                c.pill(if (TimerState.running()) "Pause" else "Resume", if (TimerState.running()) "pause" else "play", true, T.teal) {
                    Store.put("timer_auto_paused", false)
                    Store.put("timer_idle_paused", false)
                    if (TimerState.running()) TimerState.pause() else TimerState.resume()
                    h.refresh()
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
            r.addView(
                c.pill("Stop and save", "stop", false) {
                    val result = TimerState.finish(true)
                    TimerService.stop(c)
                    c.toast(result.message)
                    h.refresh()
                },
            )
            card.addView(r, lp(-2, -2, 12))
        }
        card.whileAttached(1000) { paintState() }
        // soft entrance: only when the card was not just shown (rebuilds must not replay it)
        val nowMs = System.currentTimeMillis()
        if (nowMs - timerIntroAt > 60_000L) {
            timerIntroAt = nowMs
            card.alpha = 0f
            card.translationY = T.dp(10).toFloat()
            card.animate().alpha(1f).translationY(0f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator(1.4f)).start()
        }
        return card
    }

    // ---------------- history (Regain-style stacked graph) ----------------
    /** All sessions of one day, grouped with subject colours. */
    private fun dayStudy(c: android.app.Activity, d: LocalDate) {
        val rows = Store.rows("sessions").filter { Repo.dayOf(it.optLong("start")) == d }.sortedBy { it.optLong("start") }
        val box = c.vbox()
        box.padDp(18, 6, 18, 6)
        val tot = rows.sumOf { it.optInt("mins") }
        box.addView(c.text("Total ${fmtMins(tot)} in ${rows.size} sessions", 14f, 3, T.text), lp(-2, -2, 8))
        rows.forEach { s ->
            val sub = s.optString("subject")
            val col = T.subjectColor(sub)
            val tm = java.time.Instant.ofEpochMilli(s.optLong("start")).atZone(Repo.zone()).toLocalTime()
            val topic = s.optString("topic")
            box.addView(
                c.hbox().apply {
                    padDp(10, 8, 10, 8)
                    background = T.round(T.withAlpha(col, 0.12f), 10)
                    addView(c.text("%02d:%02d".format(tm.hour, tm.minute), 12f, 2, T.text3), LinearLayout.LayoutParams(T.dp(46), -2))
                    addView(c.text(sub + (if (topic.isNotBlank()) " - $topic" else ""), 13f, 2, T.textAccent(col), 2), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(c.text(fmtMins(s.optInt("mins")), 13f, 3, T.text))
                },
                lp(-1, -2, 4),
            )
        }
        if (rows.isEmpty()) box.addView(c.emptyNote("No sessions"))
        Dlg.view(c, "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} study", box)
    }

    private fun history(h: Host): View {
        val c = h.act
        val card = Card(c)
        var range = Store.i("hist_range", 0)
        card.addView(c.cardHeader("chart", "Study history", T.amber))
        val holder = c.vbox()
        card.addView(holder, lp(-1, -2, 10))

        fun draw() {
            holder.removeAllViews()
            val n = if (range == 0) 7 else 30
            val days = (n - 1 downTo 0).map { LocalDate.now(Repo.zone()).minusDays(it.toLong()) }
            val data = Repo.byDaySubject(days)
            val subjects =
                data.flatMap { it.keys }.distinct().sortedBy {
                        s ->
                    -data.sumOf { it[s] ?: 0 }
                }
            val stacks = data.map { m -> subjects.mapNotNull { s -> m[s]?.let { T.subjectColor(s) to it / 60f } } }
            val labels =
                days.map {
                    if (n == 7) {
                        it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(2)
                    } else if (it.dayOfMonth % 5 == 0) {
                        "${it.dayOfMonth}"
                    } else {
                        ""
                    }
                }
            holder.addView(StackBars(c, labels, stacks).apply { heightDp = Store.i("history_chart_height", 160).coerceIn(80, 240) })
            val tot = data.sumOf { it.values.sum() }
            holder.addView(c.text("Total ${fmtMins(tot)}  -  avg ${fmtMins(tot / n)} / day", 12.5f, 2, T.text2), lp(-2, -2, 6))
            val leg = c.hbox()
            subjects.take(8).forEach {
                    s ->
                leg.addView(View(c).apply { background = T.round(T.subjectColor(s), 4) }, LinearLayout.LayoutParams(T.dp(8), T.dp(8)))
                leg.addView(c.text(" $s ${fmtMins(data.sumOf { it[s] ?: 0 })}", 11.5f, 1, T.text3), lpm(-2, -2, 2, 0, 12, 0))
            }
            if (subjects.isEmpty()) {
                holder.addView(
                    c.emptyNote("Start the study timer or a focus session to see your hours here"),
                )
            } else {
                holder.addView(c.chipRow(leg), lp(-1, -2, 8))
                val tots = data.map { it.values.sum() }
                val bestI = tots.indices.maxByOrNull { tots[it] } ?: 0
                var streak = 0
                for (i in tots.indices.reversed()) { if (tots[i] > 0) streak++ else if (i != tots.size - 1) break }
                val st = c.hbox()
                st.addView(PyqUi.chip(c, "Best ${days[bestI].dayOfMonth}/${days[bestI].monthValue}: ${fmtMins(tots[bestI])}", T.sage, true))
                st.addView(PyqUi.chip(c, "${tots.count { it > 0 }}/$n active days", T.teal, true), lpm(-2, -2, 6, 0, 0, 0))
                st.addView(PyqUi.chip(c, "Streak $streak d", T.amber, true), lpm(-2, -2, 6, 0, 0, 0))
                holder.addView(c.chipRow(st), lp(-1, -2, 8))
                holder.addView(c.text("Days (tap one)", 12f, 3, T.text2), lp(-2, -2, 10))
                days.indices.reversed().filter { tots[it] > 0 }.take(10).forEach { i ->
                    val d = days[i]
                    val frac = tots[i].toFloat() / tots[bestI].coerceAtLeast(1)
                    val topS = data[i].entries.maxByOrNull { it.value }?.key ?: ""
                    val col = T.subjectColor(topS)
                    holder.addView(
                        c.hbox().apply {
                            padDp(10, 8, 10, 8)
                            background = T.round(T.withAlpha(col, 0.12f), 10)
                            addView(c.text("${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}", 12.5f, 2, T.text), LinearLayout.LayoutParams(T.dp(54), -2))
                            addView(View(c).apply { background = T.round(col, 4) }, LinearLayout.LayoutParams(0, T.dp(8), (frac * 3f).coerceAtLeast(0.08f)))
                            addView(View(c), LinearLayout.LayoutParams(0, 1, (3f - frac * 3f).coerceAtLeast(0.01f)))
                            addView(c.text(fmtMins(tots[i]), 12.5f, 3, T.textAccent(col)), lpm(-2, -2, 8, 0, 0, 0))
                            tap(false) { dayStudy(c, d) }
                        },
                        lp(-1, -2, 4),
                    )
                }
            }
        }
        card.addView(
            Segmented(c, listOf("7 days", "30 days"), range) {
                range = it
                Store.put("hist_range", it)
                draw()
            },
            lp(-2, -2, 10),
        )
        draw()
        card.addView(
            Collapsible(c, "Sessions", "", false, "sess") {
                val rows = Store.rows("sessions").sortedByDescending { it.optLong("start") }.take(25)
                if (rows.isEmpty()) addView(c.emptyNote("No sessions yet"))
                rows.forEach {
                        s ->
                    val d = Repo.dayOf(s.optLong("start"))
                    val topic = s.optString("topic")
                    val label = s.optString("subject") + (if (topic.isNotBlank()) " - $topic" else "") + "  " + d.dayOfMonth + " " + d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                    addView(
                        c.hbox().apply {
                            padDp(0, 7, 0, 7)
                            addView(
                                View(c).apply { background = T.round(T.subjectColor(s.optString("subject")), 4) },
                                LinearLayout.LayoutParams(T.dp(8), T.dp(8)),
                            )
                            addView(c.text(label, 13f, 1, T.text2, 2), lpm(0, -2, 10, 0, 0, 0, 1f))
                            addView(c.text(fmtMins(s.optInt("mins")), 13f, 2, T.text2))
                        },
                    )
                }
            },
        )
        card.addView(
            c.pill("Add hours manually", "plus", false) {
                Dlg.input(c, "Minutes studied today", "e.g. 90", "", true, false, "Add") { m ->
                    m.toIntOrNull()?.let {
                        if (it in 1..1000) {
                            val now = System.currentTimeMillis()
                            Store.add(
                                "sessions",
                                obj(
                                    "start" to now - it * 60000L,
                                    "end" to now,
                                    "mins" to it,
                                    "subject" to TimerState.subject(),
                                    "kind" to "manual",
                                ),
                            )
                        }
                    }
                }
            },
            lp(-2, -2, 8),
        )
        return card
    }

    // ---------------- 3D syllabus ----------------
    private fun syl3d(h: Host): View {
        val c = h.act
        val card = Card(c, 28)
        val z = Zite.data(c)
        card.addView(
            c.cardHeader("grid", "Prelims syllabus", T.slate, c.text(if (z.live) "live from Zite" else "snapshot", 11f, 1, T.text3)),
        )
        val ov = Syl.overall(z)
        val slices =
            z.syl.map {
                Donut3D.Slice(
                    Syl.short(it.name),
                    it.micros.size.toFloat().coerceAtLeast(1f),
                    T.subjectColor(it.name),
                    0.35f + Syl.subjectProgress(z, it) * 0.65f,
                    it,
                )
            }
        val dn =
            Donut3D(c).apply {
                this.slices = slices
                centerTop = pct(ov)
                centerBottom = "covered"
            }
        card.addView(dn, lp(-1, -2, 8))
        // topic counts and a one-tap "what next" suggestion from the least-covered subject
        var done = 0; var learning = 0; var fresh = 0
        z.syl.forEach { sj -> sj.micros.forEach { m -> when (Syl.microState(z, sj.name, m.name)) { Syl.St.DONE -> done++; Syl.St.LEARNING -> learning++; Syl.St.NEW -> fresh++ } } }
        val cc = c.hbox()
        cc.addView(PyqUi.chip(c, "$done done", T.sage, true), lpm(-2, -2, 0, 0, 8, 0))
        cc.addView(PyqUi.chip(c, "$learning in progress", T.amber, false), lpm(-2, -2, 0, 0, 8, 0))
        cc.addView(PyqUi.chip(c, "$fresh not started", T.slate, false), lpm(-2, -2, 0, 0, 8, 0))
        card.addView(c.chipRow(cc), lp(-1, -2, 6))
        val weakest = z.syl.filter { it.micros.isNotEmpty() }.minByOrNull { Syl.subjectProgress(z, it) }
        val nextMicro = weakest?.micros?.firstOrNull { Syl.microState(z, weakest.name, it.name) != Syl.St.DONE }
        if (weakest != null && nextMicro != null) {
            card.addView(
                c.pill("Next: " + nextMicro.name.take(28) + " (" + Syl.short(weakest.name) + ")", "bolt", false, T.subjectColor(weakest.name)) {
                    Store.put("next_topic_subject", weakest.name)
                    Store.put("next_topic_name", nextMicro.name)
                    Store.changed()
                    c.toast("Set as your next topic")
                    h.refresh()
                },
                lp(-2, -2, 4),
            )
        }
        val detail = c.vbox()
        card.addView(detail, lp(-1, -2, 4))

        fun legend() {
            detail.removeAllViews()
            detail.addView(c.text("Tap a slice for micro-topics. Slice brightness = progress.", 11.5f, 0, T.text3))
            detail.addView(
                HBars(
                    c,
                    z.syl.map {
                        Row(
                            Syl.short(it.name),
                            Syl.subjectProgress(z, it),
                            T.subjectColor(it.name),
                            "${(Syl.subjectProgress(z, it) * 100).toInt()}%",
                            it,
                        )
                    },
                    28,
                ).apply {
                    onRow = {
                            r ->
                        val i = z.syl.indexOf(r.tag as Subj)
                        dn.selected = i
                        dn.invalidate()
                        show(c, h, detail, z, r.tag as Subj) { legend() }
                    }
                },
                lp(-1, -2, 6),
            )
        }
        dn.onPick = { i -> if (i >= 0) show(c, h, detail, z, z.syl[i]) { legend() } else legend() }
        legend()
        return card
    }

    private fun show(
        c: Activity,
        h: Host,
        box: LinearLayout,
        z: ZData,
        s: Subj,
        back: () -> Unit,
    ) {
        box.removeAllViews()
        val col = T.subjectColor(s.name)
        var dirty = false
        box.addView(
            c.hbox().apply {
                addView(View(c).apply { background = T.round(col, 5) }, LinearLayout.LayoutParams(T.dp(10), T.dp(10)))
                addView(c.text(s.name, 15f, 3), lpm(0, -2, 8, 0, 0, 0, 1f))
                addView(
                    c.iconBtn("close", T.text2, 30) {
                        if (dirty) Store.changed()
                        back()
                    },
                )
            },
        )
        val r = z.subjResp[s.name]
        val att = (r?.get(0) ?: 0) + (r?.get(1) ?: 0)
        val practice =
            when {
                att >= 5 -> "practice accuracy ${(r!![0] * 100 / att)}% ($att answers)"
                att > 0 -> "$att answers; accuracy shown after 5"
                else -> "no practice yet"
            }
        box.addView(c.text("${s.micros.size} micro-topics  -  ${s.q} PYQs  -  $practice", 12f, 1, T.text3), lp(-2, -2, 4))
        val dot = mapOf(Syl.St.DONE to T.sage, Syl.St.LEARNING to T.amber, Syl.St.NEW to T.text3)
        box.addView(
            Collapsible(c, "Micro-topics", "Tap to mark done; untick needs the reset password", true, null) {
                s.micros.sortedByDescending { it.q }.forEach { m ->
                    val st = Syl.microState(z, s.name, m.name)
                    val key = s.name + "|" + m.name
                    val stateDot = View(c).apply { background = T.round(dot[st] ?: T.text3, 5) }
                    addView(
                        c.hbox().apply {
                            padDp(0, 8, 0, 8)
                            addView(stateDot, LinearLayout.LayoutParams(T.dp(9), T.dp(9)))
                            addView(c.text(m.name, 13f, 1, T.text, 2), lpm(0, -2, 10, 0, 8, 0, 1f))
                            addView(c.text("${m.q} Q", 11.5f, 1, T.text3))
                            tap {
                                toggleSyllabus(c, key, false) { done ->
                                    dirty = true
                                    val hasAttempts = (z.microResp[key]?.let { it[0] + it[1] > 0 } == true)
                                    stateDot.background =
                                        T.round(
                                            if (done) {
                                                T.sage
                                            } else if (hasAttempts) {
                                                T.amber
                                            } else {
                                                T.text3
                                            },
                                            5,
                                        )
                                }
                            }
                            setOnLongClickListener {
                                Dlg.info(
                                    c,
                                    m.name,
                                    m.subs.sortedByDescending { it.q }.joinToString(
                                        "\n",
                                    ) { (it.name.ifBlank { "General" }) + "  (" + it.q + ")" },
                                )
                                true
                            }
                        },
                    )
                }
            },
        )
    }

    private fun toggleSyllabus(
        c: Activity,
        key: String,
        notify: Boolean,
        onChanged: (Boolean) -> Unit = {},
    ) {
        val wasDone = key in Syl.doneSet()
        val change = {
            Syl.toggle(key)
            onChanged(!wasDone)
            if (notify) Store.changed()
        }
        if (wasDone) ResetGate.verifyAndBackup(c, change) else change()
    }

    // ---------------- prelims insight ----------------
    private fun prelims(h: Host): View {
        val c = h.act
        val card = Card(c)
        val z = Zite.data(c)
        card.addView(c.cardHeader("trend", "Prelims insight", T.terra))
        val att = z.attempts.filter { it.isMock }
        val avg = if (att.isEmpty()) 0.0 else att.map { it.acc }.average()
        val c0 = z.subjResp.values.sumOf { it[0] }
        val w0 = z.subjResp.values.sumOf { it[1] }
        val prac = if (c0 + w0 > 0) c0.toFloat() / (c0 + w0) else 0f
        val rings = c.hbox()

        fun rg(
            p: Float,
            col: Int,
            big: String,
            small: String,
        ) {
            rings.addView(Ring(c, p, col, big, small, 8), LinearLayout.LayoutParams(0, T.dp(92), 1f))
        }
        rg(Syl.overall(z), T.slate, pct(Syl.overall(z)), "syllabus")
        rg(prac, T.sage, pct(prac), "accuracy")
        rg(avg.toFloat(), T.terra, pct(avg.toFloat()), "mock avg")
        card.addView(rings, lp(-1, -2, 12))
        val rows =
            z.syl.filter {
                val r = z.subjResp[it.name]
                r != null && r[0] + r[1] >= 5
            }.map {
                val r = z.subjResp[it.name]!!
                Row(
                    Syl.short(it.name),
                    r[0].toFloat() / (r[0] + r[1]),
                    T.subjectColor(it.name),
                    "${r[0] * 100 / (r[0] + r[1])}%  (${r[0] + r[1]})",
                )
            }
        card.addView(c.text("Accuracy by subject (minimum 5 answers)", 12f, 2, T.text2), lp(-2, -2, 14))
        if (rows.isEmpty()) {
            card.addView(
                c.emptyNote("Practise in the PYQ portal and this fills in"),
            )
        } else {
            card.addView(HBars(c, rows, 28), lp(-1, -2, 4))
        }
        // weakest subjects -> one tap puts them in today's plan
        val weak = rows.sortedBy { it.value }.take(3)
        if (weak.isNotEmpty()) {
            card.addView(c.text("Focus next: " + weak.joinToString("  |  ") { it.label + " " + it.right.substringBefore("%") + "%" }, 12f, 1, T.textAccent(T.terra)), lp(-2, -2, 8))
            card.addView(
                c.pill("Add weak subjects to today's plan", "plus", false, T.terra) {
                    val have = Store.rows("tasks").filter { it.optString("date") == Store.today() }.map { it.optString("text") }.toSet()
                    var n = 0
                    weak.forEach { w -> val t = "Practise PYQs: " + w.label; if (t !in have) { Repo.addTask(t); n++ } }
                    c.toast(if (n > 0) "Added $n to today's plan" else "Already in today's plan")
                    Store.changed()
                },
                lp(-2, -2, 6),
            )
        }
        card.addView(
            Collapsible(c, "PYQs by year and subject", "From the Zite PYQ Questions table", false, "pyq_years") {
                val years = z.pyqYears.toSortedMap(compareByDescending { it })
                if (years.isEmpty()) addView(c.emptyNote("Sync Zite to load year-level PYQ counts"))
                years.forEach { (year, subjects) ->
                    val total = subjects.values.sum()
                    addView(
                        c.hbox().apply {
                            addView(c.text(year.toString(), 13f, 2, T.textAccent(T.terra)), LinearLayout.LayoutParams(0, -2, 1f))
                            addView(c.text("$total PYQs", 12f, 2, T.text2))
                        },
                        lp(-1, -2, 6),
                    )
                    subjects.entries.sortedByDescending { it.value }.forEach { (subject, count) ->
                        addView(c.text("$subject - $count", 11.5f, 0, T.text3), lp(-2, -2, 2))
                    }
                }
            },
        )
        val skipped = z.subjResp.values.sumOf { it[2] }
        card.addView(c.text("Skipped $skipped  -  Wrong $w0  -  Correct $c0", 11.5f, 1, T.text3), lp(-2, -2, 8))
        return card
    }

    // ---------------- mock stats ----------------
    private fun mockStats(h: Host): View {
        val c = h.act
        val card = Card(c)
        val z = Zite.data(c)
        card.addView(c.cardHeader("target", "Mock results", T.terra))
        val att =
            z.attempts.filter { it.isMock }.sortedBy { it.at } +
                Store.rows("scores").map {
                    Attempt(
                        it.optString("title", "Mock"), "Manual",
                        Repo.startOf(
                            try {
                                LocalDate.parse(it.optString("date"))
                            } catch (
                                e: Exception,
                            ) {
                                LocalDate.now(Repo.zone())
                            },
                        ),
                        it.optDouble("score"), 0, 0, 0, 0.0, 0, 0,
                    )
                }
        if (att.isEmpty()) {
            card.addView(c.emptyNote("No mock attempts yet"), lp(-2, -2, 6))
        } else {
            val last = att.last()
            val best = att.maxOf { it.score }
            val avg = att.map { it.score }.average()
            card.addView(
                c.hbox().apply {
                    addView(c.statBlock("%.0f".format(last.score), "latest", T.terra), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(c.statBlock("%.0f".format(best), "best", T.sage), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(c.statBlock("%.0f".format(avg), "average", T.text), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(c.statBlock("${att.size}", "attempts", T.text), LinearLayout.LayoutParams(0, -2, 1f))
                },
                lp(-1, -2, 10),
            )
            if (att.size >= 2) {
                val d = last.score - att[att.size - 2].score
                val up = d >= 0
                card.addView(
                    c.text(
                        "${if (up) "▲ +" else "▼ "}${"%.1f".format(d)} vs previous · last 3 avg ${"%.0f".format(att.takeLast(3).map { it.score }.average())}",
                        12f, 1, if (up) T.sage else T.danger,
                    ),
                    lp(-2, -2, 6),
                )
            }
            // distance to your own safe score (tap to change)
            val goalScore = Store.i("mock_target", 110)
            val recent = att.takeLast(3).map { it.score }.average()
            val gap = goalScore - recent
            card.addView(
                c.text(
                    if (gap <= 0) "Last 3 average is ${"%.0f".format(recent)}: above your safe score of $goalScore. Tap to change." else "${"%.0f".format(gap)} marks to your safe score of $goalScore (last 3 average ${"%.0f".format(recent)}). Tap to change.",
                    11.5f, 1, if (gap <= 0) T.textAccent(T.sage) else T.textAccent(T.amber),
                ).apply {
                    tap(false) { Dlg.input(c, "Safe mock score (out of 200)", "110", goalScore.toString(), true) { v -> v.toIntOrNull()?.let { Store.put("mock_target", it.coerceIn(40, 200)); h.refresh() } } }
                },
                lp(-2, -2, 4),
            )
            if (last.c + last.w > 0) {
                val acc = last.c * 100 / (last.c + last.w)
                val attempted = last.c + last.w
                val tip = if (acc < 70 && last.w > 0) "Accuracy $acc%: cut guesses, wrong answers cost negative marks." else "Accuracy $acc% on $attempted attempted."
                card.addView(c.text(tip, 11.5f, 0, T.text2), lp(-2, -2, 4))
            }
            if (att.size >= 2) {
                card.addView(
                    LineChart(
                        c,
                        att.takeLast(8).map {
                            Repo.dayOf(it.at).let {
                                    d ->
                                "${d.dayOfMonth}/${d.monthValue}"
                            }
                        },
                        att.takeLast(8).map { it.score.toFloat() },
                        T.terra,
                    ),
                    lp(-1, -2, 8),
                )
            }
            if (last.c + last.w > 0) {
                card.addView(
                    c.text(
                        "Latest: ${last.title}  -  ${last.c} right, ${last.w} wrong, ${last.s} skipped  -  ${last.sec / 60} min",
                        11.5f,
                        1,
                        T.text3,
                    ),
                    lp(-2, -2, 6),
                )
            }
        }
        val next = z.mocks.firstOrNull { it.date?.isBefore(LocalDate.now(Repo.zone())) == false }
        if (next != null) card.addView(c.text("Next: ${next.title} on ${next.date}", 12.5f, 2, T.text2), lp(-2, -2, 8))
        card.addView(
            Collapsible(c, "All attempts", "", false, "att_all") {
                att.reversed().forEach {
                        a ->
                    addView(
                        c.hbox().apply {
                            padDp(0, 7, 0, 7)
                            addView(c.text(a.title, 12.5f, 1, T.text, 1), LinearLayout.LayoutParams(0, -2, 1f))
                            addView(c.text("%.1f".format(a.score), 13f, 3, T.textAccent(T.terra)))
                        },
                    )
                }
            },
        )
        card.addView(
            c.pill("Add score manually", "plus", false) {
                Dlg.input(c, "Mock score", "e.g. 112.5", "", false, false, "Save") { s ->
                    s.toDoubleOrNull()?.let {
                        Store.add("scores", obj("date" to Store.today(), "score" to it, "title" to "Mock"))
                    }
                }
            },
            lp(-2, -2, 8),
        )
        return card
    }

    // ---------------- zite ----------------
    private fun ziteCard(h: Host): View {
        val c = h.act
        val card = Card(c)
        val z = Zite.data(c)
        val state = Zite.syncState()
        val stateLabel =
            when (state) {
                Zite.SyncState.LIVE -> "live"
                Zite.SyncState.SYNCING -> "syncing"
                Zite.SyncState.STALE -> "stale"
                Zite.SyncState.ERROR -> "sync error"
                Zite.SyncState.CACHED -> "cached"
                Zite.SyncState.NEVER -> "not synced"
                Zite.SyncState.SNAPSHOT -> "snapshot"
            }
        val stateColor =
            when (state) {
                Zite.SyncState.LIVE -> T.sage
                Zite.SyncState.SYNCING -> T.slate
                Zite.SyncState.STALE, Zite.SyncState.ERROR -> T.danger
                else -> T.amber
            }
        card.addView(c.cardHeader("refresh", "Zite sync", T.sage, c.text(stateLabel, 11.5f, 3, T.textAccent(stateColor))))
        val last = Store.l("zite_last_ok", 0)
        val lastAt =
            if (last > 0) {
                java.text.SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH).apply {
                    timeZone = java.util.TimeZone.getTimeZone(Repo.zone())
                }.format(java.util.Date(last))
            } else {
                ""
            }
        val lastText = if (lastAt.isNotBlank()) " Last successful sync: $lastAt IST." else ""
        val detail =
            when (state) {
                Zite.SyncState.SNAPSHOT -> "Showing the bundled snapshot. Add an API key in Settings > Zite to sync."
                Zite.SyncState.CACHED -> "Showing saved Zite data; no successful sync is recorded."
                Zite.SyncState.NEVER -> "API key is set, but a successful sync has not completed."
                Zite.SyncState.SYNCING -> "Fetching the latest available Zite data."
                Zite.SyncState.ERROR -> "A recent sync was incomplete or failed."
                Zite.SyncState.STALE -> "Cached data is more than one hour old."
                Zite.SyncState.LIVE -> "Zite data is current."
            }
        card.addView(c.text(detail + lastText, 12.5f, 0, T.text2), lp(-2, -2, 6))
        val error = Store.s("zite_last_err").ifBlank { Zite.lastError }
        if (error.isNotBlank() && state == Zite.SyncState.ERROR) {
            card.addView(
                c.text("Error: " + error.take(120), 11.5f, 0, T.textAccent(T.danger)),
                lp(-2, -2, 4),
            )
        }
        // timer sessions and study-guard events travel to the Zite table "Study Timer Log"
        val zl = Store.l("zlog_last_ok", 0)
        val zq = ZiteLog.pending()
        val zlAt = if (zl > 0) java.text.SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH).format(java.util.Date(zl)) else "never"
        card.addView(
            c.text("Timer log: " + (if (zq == 0) "all sent" else "$zq waiting") + "  |  last pushed $zlAt", 11.5f, 1, if (zq > 20) T.textAccent(T.danger) else T.text3),
            lp(-2, -2, 6),
        )
        if (zq > 0 && Store.s("zlog_err").isNotBlank()) card.addView(c.text("Log error: " + Store.s("zlog_err").take(100), 11f, 0, T.textAccent(T.danger)), lp(-2, -2, 2))
        val r = c.hbox()
        if (zq > 0) {
            r.addView(
                c.pill("Push log", "upload", false, T.teal) {
                    ZiteLog.flush()
                    c.toast("Sending timer log...")
                    Handler(Looper.getMainLooper()).postDelayed({ h.refresh() }, 2500)
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
        }
        r.addView(
            c.pill("Sync now", "refresh", true, T.sage) {
                if (!Zite.hasKey()) {
                    h.openSettings("zite")
                } else {
                    c.toast("Syncing...")
                    Thread {
                        val m = Zite.sync(c, true)
                        c.runOnUiThread {
                            c.toast(m)
                            h.refresh()
                        }
                    }.start()
                }
            },
            lpm(-2, -2, 0, 0, 8, 0),
        )
        r.addView(
            c.pill("Open portal", "link", false) {
                try {
                    c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Store.s("zite_portal", Zite.PORTAL))))
                } catch (e: Exception) { Log.e("cards", e) }
            },
        )
        card.addView(r, lp(-2, -2, 10))
        return card
    }

    // ---------------- AI ----------------
    private fun aiCard(h: Host): View {
        val c = h.act
        val card = Card(c)
        val p = Ai.provider()
        card.addView(c.cardHeader("sparkle", "AI assistant", T.plum, c.text(p.name, 11.5f, 2, T.text3)))
        val last = Ai.history().lastOrNull { it.optString("role") == "model" }
        if (last != null) card.addView(c.text(last.optString("text").take(260), 13f, 0, T.text2, 5), lp(-2, -2, 8))
        val row = c.hbox()
        val e = Dlg.field(c, if (Ai.ready()) "Ask anything about your prep" else "Add an AI key in Settings > AI")
        e.setSingleLine()
        e.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        row.addView(e, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(c.hspace(8))
        row.addView(
            c.iconBtn("up", T.contentColor(T.plum), 44) {
                val s = e.text.toString().trim()
                if (s.isNotEmpty()) h.openChat(s)
            }.also { it.background = T.round(T.plum, 14) },
        )
        e.setOnEditorActionListener { _, _, _ ->
            val s = e.text.toString().trim()
            if (s.isNotEmpty()) h.openChat(s)
            true
        }
        card.addView(row, lp(-1, -2, 10))
        // one-tap prompts built from today's real data
        val nt = Store.s("next_topic_name")
        val prompts =
            listOfNotNull(
                "Plan" to "Make a realistic plan for the rest of today. Studied so far: ${fmtMins(Repo.minutesOn(LocalDate.now(Repo.zone())))}, goal ${fmtMins(Store.i("study_goal_min", 360))}. Revision due: ${Repo.revisionsDue().size}.",
                if (nt.isNotBlank()) "Explain topic" to "Explain \"$nt\" for UPSC Prelims in simple Hindi-English with 5 key points and 3 likely MCQ traps." else null,
                "Quiz me" to "Ask me 5 UPSC Prelims MCQs one by one, starting with my weakest subject. Wait for my answer before the next.",
                "Philosophy" to "Give me one Philosophy optional 10-marker question with a model answer structure (intro, thinkers, critique, conclusion).",
                "Ethics case" to "Give me one GS4 case study with stakeholders, options and a model answer outline.",
            )
        val pr = c.hbox()
        prompts.forEach { (l, q) -> pr.addView(c.pill(l, null, false, T.plum) { h.openChat(q) }, lpm(-2, -2, 0, 0, 8, 0)) }
        card.addView(c.chipRow(pr), lp(-1, -2, 8))
        val chips = c.hbox()
        chips.addView(c.pill("Open chat", "sparkle", false) { h.openChat() }, lpm(-2, -2, 0, 0, 8, 0))
        Ai.installedAiApps(c).take(5).forEach {
                a ->
            chips.addView(
                c.pill(a.label.take(16), null, false) { if (!Ai.openApp(c, a.pkg)) c.toast("Cannot open") },
                lpm(-2, -2, 0, 0, 8, 0),
            )
        }
        card.addView(c.chipRow(chips), lp(-1, -2, 10))
        return card
    }

    // ---------------- notes ----------------
    private fun notes(h: Host): View {
        val c = h.act
        val card = Card(c)
        val ns = Store.rows("notes").sortedWith(compareByDescending<JSONObject> { it.optBoolean("pin") }.thenByDescending { it.optLong("t") })
        card.addView(
            c.cardHeader(
                "note",
                "Notes",
                T.clay,
                c.iconBtn("plus", T.text2, 32) {
                    Dlg.input(c, "New note", "", "", false, true) {
                        if (it.isNotBlank()) {
                            Store.add(
                                "notes",
                                obj("date" to Store.today(), "text" to it, "t" to System.currentTimeMillis()),
                            )
                        }
                    }
                },
            ),
        )
        if (ns.isEmpty()) card.addView(c.emptyNote("No notes yet"), lp(-2, -2, 4))
        fun noteRow(n: JSONObject): View =
            c.vbox().apply {
                    padDp(0, 8, 0, 8)
                    addView(c.text((if (n.optBoolean("pin")) "[pinned] " else "") + n.optString("text"), 13f, 0, T.text, 3))
                    addView(c.text(n.optString("date"), 11f, 0, T.text3), lp(-2, -2, 2))
                    setOnLongClickListener {
                        Dlg.choose(c, "Note", listOf(if (n.optBoolean("pin")) "Unpin" else "Pin to top", "Add to Revise today", "Add to today's plan", "Copy", "Delete")) { i ->
                            val txt = n.optString("text")
                            when (i) {
                                0 -> Store.update("notes", n.optString("id")) { o -> o.put("pin", !o.optBoolean("pin")) }
                                1 -> if (Store.rows("revisions").none { r -> r.optString("topic") == txt.take(80) }) { Repo.addRevision(txt.take(80)); c.toast("Added to Revise today") } else c.toast("Already there")
                                2 -> { Repo.addTask(txt.lines().first().take(120)); c.toast("Added to plan") }
                                3 -> {
                                    val cm = c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("note", txt))
                                    c.toast("Copied")
                                }
                                else -> Store.remove("notes", n.optString("id"))
                            }
                        }
                        true
                    }
                    tap {
                        Dlg.input(
                            c,
                            "Edit note",
                            "",
                            n.optString("text"),
                            false,
                            true,
                        ) { v ->
                            if (v.isNotBlank()) {
                                Store.update("notes", n.optString("id")) {
                                    it.put("text", v)
                                }
                            }
                        }
                    }
                }
        ns.take(3).forEach { n -> card.addView(noteRow(n)) }
        if (ns.size > 3) {
            card.addView(
                Collapsible(c, "${ns.size - 3} older", "", false, "notes_more") {
                    ns.drop(3).take(30).forEach { n -> addView(noteRow(n)) }
                },
            )
        }
        return card
    }

    // ---------------- screen time ----------------
    private fun usage(h: Host): View {
        val c = h.act
        val card = Card(c)
        card.addView(c.cardHeader("clock", "Screen time today", T.clay))
        if (!Usage.granted(c)) {
            card.addView(c.text("Usage access is needed to show where your time goes.", 12.5f, 0, T.text2), lp(-2, -2, 6))
            card.addView(c.pill("Grant usage access", "shield", true, T.clay) { Usage.openSettings(c) }, lp(-2, -2, 8))
            return card
        }
        val u = Usage.today(c).toList().sortedByDescending { it.second }
        val total = u.sumOf { it.second } / 60000
        card.addView(c.text(fmtMins(total.toInt()), 26f, 3).tabular(), lp(-2, -2, 6))
        val block = Usage.distraction()
        val rows =
            u.take(6).mapIndexed {
                    i,
                    (pkg, ms),
                ->
                Row(
                    try {
                        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
                    } catch (
                        e: Exception,
                    ) {
                        pkg
                    },
                    ms / 60000f / maxOf(1f, u.first().second / 60000f),
                    if (pkg in block) T.danger else T.palette[i % 10],
                    fmtMins((ms / 60000).toInt()),
                    pkg,
                )
            }
        card.addView(
            HBars(c, rows, 28).apply {
                // tap an app: add it to (or remove it from) the distraction list right here
                onRow = { r ->
                    val pkg = r.tag as? String
                    if (pkg != null) {
                        val mine = Store.stringList("distraction_apps")
                        val inList = pkg in mine
                        Dlg.choose(c, r.label, listOf(if (inList) "Remove from distraction list" else "Add to distraction list", "Mark as study app")) { w ->
                            if (w == 0) {
                                Store.setStringList("distraction_apps", if (inList) mine - pkg else mine + pkg)
                            } else {
                                Store.setStringList("study_apps", (Store.stringList("study_apps") + pkg).distinct())
                            }
                            Store.changed()
                            h.refresh()
                        }
                    }
                }
            },
            lp(-1, -2, 8),
        )
        card.addView(c.text("Red = in your distraction list. Tap an app to change it.", 11f, 0, T.text3), lp(-2, -2, 4))
        val gw = StudyGuard.wasteTodayMs() / 60000
        if (gw > 0 || StudyGuard.strikesToday() > 0) card.addView(c.text("Study guard today: $gw min of timer-time not counted, ${StudyGuard.strikesToday()} video stops", 11.5f, 1, T.textAccent(T.amber)), lp(-2, -2, 4))
        val dist = (u.filter { it.first in block }.sumOf { it.second } / 60000).toInt()
        val insight = c.text("Distraction: ${fmtMins(dist)}", 12.5f, 1, if (dist > 60) T.danger else T.sage)
        card.addView(insight, lp(-2, -2, 6))
        val todayMins = total.toInt()
        Thread {
            try {
                val y = LocalDate.now(Repo.zone()).minusDays(1)
                val m = Usage.on(c, y)
                val yTot = (m.values.sum() / 60000).toInt()
                val yDist = (m.filterKeys { it in block }.values.sum() / 60000).toInt()
                val dTot = todayMins - yTot
                val line = "Distraction: ${fmtMins(dist)} (yesterday ${fmtMins(yDist)}) · Total ${if (dTot >= 0) "+" else "-"}${fmtMins(kotlin.math.abs(dTot))} vs yesterday"
                insight.post { insight.text = line }
            } catch (e: Exception) {
                Log.e("usage", e)
            }
        }.start()
        card.addView(
            c.pill("Edit distraction list in Settings", "shield", false, T.clay) { c.startActivity(Intent(c, SettingsActivity::class.java)) },
            lp(-2, -2, 6),
        )
        return card
    }

    // ---------------- links ----------------
    private fun links(h: Host): View {
        val c = h.act
        val card = Card(c)
        card.addView(c.cardHeader("link", "Quick links", T.slate, c.iconBtn("plus", T.text2, 32) { addLink(c) }))
        val ls = listOf(obj("title" to "PYQ and mock portal (Zite)", "url" to Store.s("zite_portal", Zite.PORTAL)), obj("title" to "Study Timer Log (Zite)", "url" to "https://app.zite.com/database/4ac0c0b6fa0504e9/t8R3ZcKycr9")) + Store.rows("links")
        ls.forEach { l ->
            card.addView(
                c.hbox().apply {
                    padDp(0, 9, 0, 9)
                    addView(c.icon("globe", T.slate, 18))
                    val tcol = c.vbox()
                    tcol.addView(c.text(l.optString("title"), 14f, 1, T.text, 1))
                    tcol.addView(c.text(try { Uri.parse(l.optString("url")).host.orEmpty().removePrefix("www.") } catch (e: Exception) { "" }, 11f, 0, T.text3, 1), lp(-2, -2, 1))
                    addView(tcol, lpm(0, -2, 10, 0, 0, 0, 1f))
                    addView(c.icon("chev", T.text3, 16, 2f))
                    if (l.has("id")) {
                        setOnLongClickListener {
                            Dlg.choose(c, l.optString("title"), listOf("Edit title", "Edit address", "Copy address", "Delete")) { w ->
                                when (w) {
                                    0 -> Dlg.input(c, "Link title", "title", l.optString("title")) { t -> if (t.isNotBlank()) { Store.update("links", l.optString("id")) { it.put("title", t) }; h.refresh() } }
                                    1 -> Dlg.input(c, "Link URL", "https://", l.optString("url")) { u -> Store.update("links", l.optString("id")) { it.put("url", normUrl(u)) }; h.refresh() }
                                    2 -> { (c.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("link", l.optString("url"))); c.toast("Copied") }
                                    3 -> Dlg.confirm(c, "Delete link", "Remove \"" + l.optString("title") + "\"?", "Delete") { Store.remove("links", l.optString("id")); h.refresh() }
                                }
                            }
                            true
                        }
                    }
                    tap {
                        try {
                            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.optString("url"))))
                        } catch (
                            e: Exception,
                        ) {
                            c.toast("Cannot open link")
                        }
                    }
                },
                lp(-1, -2, 2),
            )
        }
        return card
    }

    private fun normUrl(u: String): String {
        val t = u.trim()
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    private fun addLink(c: Activity) {
        Dlg.input(
            c,
            "Link title",
            "e.g. CA Tracker",
        ) { t ->
            if (t.isNotBlank()) {
                Dlg.input(
                    c,
                    "Link URL",
                    "https://",
                ) { u ->
                    if (u.contains(".") && !u.contains(" ")) {
                        Store.add("links", obj("title" to t, "url" to normUrl(u)))
                    } else {
                        c.toast("Enter a valid address, e.g. example.com")
                    }
                }
            }
        }
    }

    // ---------------- next topics (smart suggestion) ----------------
    private fun nextTopic(h: Host): View {
        val c = h.act
        val card = Card(c)
        val z = Zite.data(c)
        card.addView(
            c.cardHeader(
                "bolt",
                "Next topics to study",
                T.gold,
                c.iconBtn("pencil", T.text2, 32) {
                    val subjects = z.syl.filter { it.micros.isNotEmpty() }
                    if (subjects.isEmpty()) {
                        c.toast("Sync the Prelims syllabus first")
                        return@iconBtn
                    }
                    Dlg.choose(c, "Select a syllabus subject", subjects.map { it.name }) { si ->
                        val subject = subjects[si]
                        Dlg.choose(c, "Select a topic", subject.micros.map { it.name }) { mi ->
                            val micro = subject.micros[mi]
                            Store.put("next_topic_subject", subject.name)
                            Store.put("next_topic_name", micro.name)
                            Store.changed()
                            h.refresh()
                        }
                    }
                },
            ),
        )
        val selectedSubject = z.syl.firstOrNull { it.name == Store.s("next_topic_subject") }
        val selectedTopic = selectedSubject?.micros?.firstOrNull { it.name == Store.s("next_topic_name") }
        if (selectedSubject != null && selectedTopic != null) {
            val status =
                when (Syl.microState(z, selectedSubject.name, selectedTopic.name)) {
                    Syl.St.DONE -> "Completed"
                    Syl.St.LEARNING -> "In progress"
                    Syl.St.NEW -> "Not started"
                }
            card.addView(
                c.hbox().apply {
                    padDp(0, 8, 0, 8)
                    addView(
                        View(c).apply { background = T.round(T.subjectColor(selectedSubject.name), 5) },
                        LinearLayout.LayoutParams(T.dp(8), T.dp(8)),
                    )
                    addView(
                        c.text("${selectedTopic.name}\n${selectedSubject.name} - ${selectedTopic.q} PYQs - $status", 12.5f, 1, T.text2, 2),
                        lpm(0, -2, 10, 0, 8, 0, 1f),
                    )
                    tap {
                        Dlg.info(
                            c,
                            selectedTopic.name,
                            selectedTopic.subs.sortedByDescending {
                                it.q
                            }.joinToString(
                                "\n",
                            ) { (it.name.ifBlank { "General" }) + "  (" + it.q + ")" }.ifBlank { "No topic details available." },
                        )
                    }
                },
                lp(-1, -2, 6),
            )
            if (!TimerState.active()) {
                card.addView(
                    c.pill("Study selected topic", "play", true, T.gold) {
                        if (!c.canOverlay()) {
                            Dlg.confirm(
                                c,
                                "Allow floating timer",
                                "Display over other apps is needed for the floating timer. The timer still runs in a notification without it.",
                                "Open settings",
                            ) {
                                c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
                            }
                        }
                        TimerState.start(Syl.short(selectedSubject.name), TimerState.mode(), selectedTopic.name)
                        TimerService.start(c)
                        h.refresh()
                    },
                    lp(-2, -2, 4),
                )
            }
            val acts = c.hbox()
            acts.addView(
                c.pill("Add to plan", "plus", false, T.gold) {
                    Repo.addTask("Study: " + selectedTopic.name.take(80))
                    c.toast("Added to today's plan")
                    Store.changed()
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
            acts.addView(
                c.pill("Revise later", "refresh", false, T.terra) {
                    Repo.addRevision(selectedTopic.name.take(80))
                    c.toast("Added to revision")
                    Store.changed()
                },
                lpm(-2, -2, 0, 0, 8, 0),
            )
            card.addView(c.chipRow(acts), lp(-1, -2, 6))
        }
        // biggest PYQ weight first, among topics not done; weak accuracy bumps priority
        val cand =
            z.syl.flatMap { s -> s.micros.map { m -> Triple(s, m, Syl.microState(z, s.name, m.name)) } }.filter { it.third != Syl.St.DONE }
                .sortedByDescending {
                        (s, m, st) ->
                    val r = z.microResp[s.name + "|" + m.name]
                    val acc = if (r != null && r[0] + r[1] > 0) r[0].toFloat() / (r[0] + r[1]) else 0.5f
                    m.q * (1.4f - acc) * (if (st == Syl.St.LEARNING) 1.15f else 1f)
                }.take(4)
        if (cand.isEmpty()) card.addView(c.emptyNote("Syllabus complete. Revise and take mocks."), lp(-2, -2, 6))
        cand.forEachIndexed { i, (s, m, st) ->
            card.addView(
                c.hbox().apply {
                    padDp(0, 9, 0, 9)
                    addView(View(c).apply { background = T.round(T.subjectColor(s.name), 5) }, LinearLayout.LayoutParams(T.dp(8), T.dp(8)))
                    val col = c.vbox()
                    col.addView(c.text(m.name, 13.5f, 2, T.text, 2))
                    col.addView(
                        c.text(
                            Syl.short(s.name) + "  -  ${m.q} PYQs" + (if (st == Syl.St.LEARNING) "  -  in progress" else ""),
                            11.5f,
                            0,
                            T.text3,
                        ),
                        lp(-2, -2, 1),
                    )
                    addView(col, lpm(0, -2, 12, 0, 8, 0, 1f))
                    addView(
                        c.iconBtn("sparkle", T.plum, 32) {
                            h.openChat(
                                "Teach me " + m.name + " (" + s.name + ") for UPSC Prelims: key facts, common traps and 5 practice MCQs.",
                            )
                        },
                    )
                    addView(c.iconBtn("check", T.sage, 32) { toggleSyllabus(c, s.name + "|" + m.name, true) })
                },
                lp(-1, -2, if (i == 0) 6 else 0),
            )
        }
        card.addView(c.text("Ranked by past-paper weight and your weak accuracy", 11f, 0, T.text3), lp(-2, -2, 6))
        return card
    }

    // ---------------- tools ----------------
    private fun tools(h: Host): View {
        val c = h.act
        val card = Card(c)
        card.addView(c.cardHeader("sliders", "Tools", T.slate))

        fun tile(
            ic: String,
            label: String,
            tint: Int,
            f: () -> Unit,
        ): View =
            c.vbox().apply {
                gravity = Gravity.CENTER
                padDp(6, 12, 6, 12)
                background = T.round(T.inset, 16)
                addView(c.icon(ic, tint, 24, 1.9f))
                addView(c.text(label, 11.5f, 2, T.text2, 1).apply { gravity = Gravity.CENTER }, lp(-2, -2, 6))
                tap { f() }
            }
        val r1 = c.hbox(false)
        val r2 = c.hbox(false)
        listOf(
            tile("search", "Circle to Search", T.plum) {
                CircleService.capture(c)
            },
            tile("sparkle", "Assistant", T.teal) {
                if (!Ai.assist(c)) c.toast("No assistant")
            },
            tile("lock", "Lock screen", T.slate) { CircleService.lock(c) },
        ).forEach { r1.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        listOf(
            tile("bell", "Notifications", T.amber) {
                CircleService.shade(c)
            },
            tile("note", "Quick note", T.clay) {
                c.startActivity(Intent(c, CaptureActivity::class.java))
            },
            tile("gear", "Settings", T.text2) { h.openSettings() },
        ).forEach { r2.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        card.addView(r1, lp(-1, -2, 10))
        card.addView(r2, lp(-1, -2, 8))
        val r3 = c.hbox(false)
        listOf(
            tile("sparkle", "Study toolkit", T.sage) { Toolkit.open(c) },
            tile("bolt", "Automation", T.amber) { Auto.open(c) },
            tile("calendar", "Mock schedule", T.slate) { Toolkit.mockSchedule(c) },
        ).forEach { r3.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        card.addView(r3, lp(-1, -2, 8))
        val r3b = c.hbox(false)
        val r3d = c.hbox(false)
        val tiles3 =
            listOf(
                tile("grid", "PYQ explorer", T.terra) { PyqUi.explorer(h.act) },
                tile("plus", "Add study hours", T.sage) { ManualHours.add(h.act) },
                tile("clock", "Study log", T.teal) { ManualHours.sessionLog(h.act) },
                tile("bolt", "Score history", T.gold) { DayScore.historyDialog(h.act) },
                tile("target", "Weak topics", T.danger) { PaceCard.makeWeakTarget(h.act) },
                tile("refresh", "Restart + clean", T.danger) { Restart.ask(h.act) },
                tile("timer", "Show timer", T.teal) { TimerState.bringBack(c) },
            )
        // four per row so labels never clip on a narrow screen
        tiles3.take(4).forEach { r3b.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        tiles3.drop(4).forEach { r3d.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        r3d.addView(View(c), lpm(0, 1, 0, 0, 8, 0, 1f))
        card.addView(r3b, lp(-1, -2, 8))
        card.addView(r3d, lp(-1, -2, 8))
        // quick switches for the guard features
        val r5 = c.hbox(false)
        val hands = Store.b("hands_off", false)
        val guard = Store.b("guard_on", true)
        listOf(
            tile("shield", if (hands) "Hands-off: on" else "Hands-off: off", T.rose) {
                Store.put("hands_off", !hands)
                CircleService.inst?.updateEdges()
                h.refresh()
            },
            tile("timer", if (guard) "Study guard: on" else "Study guard: off", T.sage) {
                Store.put("guard_on", !guard)
                h.refresh()
            },
            tile("refresh", "Push timer log", T.teal) {
                ZiteLog.flush()
                c.toast(if (ZiteLog.pending() == 0) "Nothing waiting" else "Sending ${ZiteLog.pending()} entries...")
            },
        ).forEach { r5.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        card.addView(r5, lp(-1, -2, 8))
        val r3c = c.hbox(false)
        listOf(
            tile("note", "Review log", T.plum) { Review.log(h.act) },
            tile("checkc", "Review now", T.sage) { Review.launch(c, "daily", java.time.LocalDate.now()) },
            tile("search", "Circle history", T.teal) { CircleService.history(h.act) },
        ).forEach { r3c.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        card.addView(r3c, lp(-1, -2, 8))
        val r4 = c.hbox(false)
        val small = Store.b("compact_cards", true)
        val smallText = Store.f("text_scale", 1f) < 0.95f
        listOf(
            tile("grid", if (small) "Small cards: on" else "Small cards: off", T.teal) {
                Store.put("compact_cards", !small)
                h.act.recreate()
            },
            tile("sliders", if (smallText) "Small text: on" else "Small text: off", T.plum) {
                Store.put("text_scale", if (smallText) 1.0 else 0.85)
                T.init(c.applicationContext)
                h.act.recreate()
            },
            tile("note", "Notebook", T.plum) { Notebook.open(h.act) },
            tile("refresh", "Update app", T.rose) {
                c.toast("Checking GitHub...")
                Thread {
                    val info = Updater.check(c)
                    h.act.runOnUiThread {
                        if (info == null) {
                            c.toast("You have the latest build (or no internet)")
                        } else {
                            Updater.offer(h.act, info) { m -> c.toast(m) }
                        }
                    }
                }.start()
            },
        ).forEach { r4.addView(it, lpm(0, -2, 0, 0, 8, 0, 1f)) }
        card.addView(r4, lp(-1, -2, 8))
        if (!CircleService.running()) {
            card.addView(
                c.pill("Enable accessibility for these", "shield", true, T.plum) {
                    CircleService.openSettings(c)
                },
                lp(-2, -2, 10),
            )
        }
        return card
    }
}
