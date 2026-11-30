package com.mission.launcher

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Zite notebook on the home screen: Highlights, Study Notes and the Mock Wrong Bank, read live from the Zite database.
 * The card shows the newest items by tab; tapping it opens a full-screen notebook with search, filters and a reader for every item.
 */
object Notebook {
    private const val T_NOTES = "tjmQf28uxYp"
    private const val T_HL = "te1LvM5TSj1"
    private const val T_WRONG = "twEWxoANtrV"
    private const val STORE = "notebook"

    /** kind: 0 highlight, 1 wrong bank, 2 study note. */
    class Item(
        val kind: Int,
        val id: String,
        val title: String,
        val body: String,
        val note: String,
        val subject: String,
        val chips: List<Pair<String, Int>>,
        val color: Int,
        val at: Long,
        val bookmarked: Boolean,
        val source: String,
    )

    @Volatile var syncing = false

    @Volatile private var lastTry = 0L

    private val KIND = listOf("Highlight", "Wrong bank", "Study note")

    fun colorOf(label: String): Int =
        when (label.lowercase()) {
            "yellow" -> T.amber
            "green" -> T.sage
            "red" -> T.danger
            "blue" -> T.teal
            "pink" -> T.rose
            "concept gap" -> T.plum
            "factual recall" -> T.amber
            "silly mistake" -> T.rose
            "misread question" -> T.clay
            "over-elimination" -> T.slate
            "risky guess" -> T.danger
            "time pressure" -> T.terra
            "to revise" -> T.danger
            "revising" -> T.amber
            "cleared" -> T.sage
            else -> T.accent
        }

    private fun f(r: JSONObject, name: String, vararg alt: String): String {
        val m = r.optJSONObject("fields") ?: r
        for (k in listOf(name) + alt) if (m.has(k) && !m.isNull(k)) return Zite.unwrap(m.opt(k)).trim()
        return ""
    }

    private fun fb(r: JSONObject, name: String, vararg alt: String): Boolean {
        val m = r.optJSONObject("fields") ?: r
        for (k in listOf(name) + alt) if (m.has(k)) return m.optBoolean(k)
        return false
    }

    private fun ts(s: String): Long = try { Instant.parse(s).toEpochMilli() } catch (e: Exception) { 0L }

    private var memo: List<Item>? = null
    private var memoCounts = Triple(0, 0, 0)
    private var memoAt = 0L

    /** Parsed items are kept in memory; only a sync (or a restore) rebuilds them. */
    @Synchronized
    fun items(): List<Item> {
        memo?.let { return it }
        val built = build()
        memo = built
        return built
    }

    private fun build(): List<Item> {
        val o = Store.obj(STORE)
        memoCounts = Triple(o.optJSONArray("hl")?.length() ?: 0, o.optJSONArray("wrong")?.length() ?: 0, o.optJSONArray("notes")?.length() ?: 0)
        memoAt = o.optLong("at", 0L)
        val out = ArrayList<Item>()
        o.optJSONArray("hl")?.objs()?.forEach { r ->
            val col = f(r, "Color", "fiEqbNQ69Bv")
            val subj = f(r, "Subject", "fi6nMATjW4M")
            val tag = f(r, "Tag", "fqqVqxMocxs")
            val chips = ArrayList<Pair<String, Int>>()
            if (col.isNotBlank()) chips.add(col to colorOf(col))
            if (tag.isNotBlank()) chips.add(tag to T.accent)
            val st = f(r, "Source Type", "fngLcE1gr8y")
            if (st.isNotBlank()) chips.add(st to T.slate)
            out.add(Item(0, r.optString("id"), f(r, "Text", "f5okeiDJzJj"), f(r, "Text", "f5okeiDJzJj"), f(r, "Note", "fa6iJfRu4Ba"), subj, chips, colorOf(col), ts(f(r, "Created", "createdAt", "fpWFU4KFUKJ")), false, f(r, "Source Label", "f9RNBUH16Y4")))
        }
        o.optJSONArray("wrong")?.objs()?.forEach { r ->
            val reason = f(r, "Mistake Reason", "f8Z91nZKt7F")
            val status = f(r, "Wrong Bank Status", "f1BtvCBAE5R")
            val conf = f(r, "Confidence", "fqmCC5uQAbN")
            val gate = f(r, "Revision Gate", "fgXv29LLXYB")
            val next = f(r, "Next Revision Date", "f2rWLxYEqqN").take(10)
            val chips = ArrayList<Pair<String, Int>>()
            if (status.isNotBlank()) chips.add(status to colorOf(status))
            if (reason.isNotBlank()) chips.add(reason to colorOf(reason))
            if (conf.isNotBlank()) chips.add(conf to T.slate)
            if (gate.isNotBlank()) chips.add(gate to T.accent)
            val theme = f(r, "Micro Theme", "fw7Zu2ZvLMy").ifBlank { f(r, "Question", "fgTPvn7XDoX") }.ifBlank { f(r, "Wrong Bank Key", "fbaWX6Xeiet") }
            val elim = f(r, "Statement Elimination Notes", "fxec7xmFBfa")
            val clear = f(r, "Clearance Notes", "freiL6QyVi5")
            val body = listOf(elim, clear).filter { it.isNotBlank() }.joinToString("\n\n")
            out.add(Item(1, r.optString("id"), theme, body.ifBlank { "Next revision: " + next.ifBlank { "not set" } }, if (body.isNotBlank() && next.isNotBlank()) "Next revision: $next" else "", f(r, "Subject", "f4bzVjWe95H"), chips, colorOf(status), ts(f(r, "Last Reviewed At", "fxfaisofV2z")).let { if (it > 0) it else ts(r.optString("createdAt")) }, false, "Mock wrong bank"))
        }
        o.optJSONArray("notes")?.objs()?.forEach { r ->
            val hl = f(r, "Highlight", "fbJ7rusTBsc")
            val note = f(r, "Note", "fugjJroH5yo")
            val bm = fb(r, "Bookmarked", "fhSFwY1JpiZ")
            val chips = ArrayList<Pair<String, Int>>()
            if (hl.isNotBlank() && hl != "None") chips.add(hl to colorOf(hl))
            if (bm) chips.add("Bookmarked" to T.amber)
            val q = f(r, "Question", "f3gH42YRvNF")
            out.add(Item(2, r.optString("id"), q.ifBlank { f(r, "Note Key", "fpdYJyCFFWD") }, note.ifBlank { "No written note yet. Handwriting and annotations are stored in the portal." }, "", "", chips, colorOf(hl), ts(f(r, "Edited At", "fqQHvRi12Nm")), bm, "Study notes"))
        }
        return out.sortedByDescending { it.at }
    }

    fun counts(): Triple<Int, Int, Int> {
        items()
        return memoCounts
    }

    fun lastOk(): Long {
        items()
        return memoAt
    }

    fun ago(): String {
        val t = lastOk()
        if (t <= 0) return "not synced yet"
        val m = (System.currentTimeMillis() - t) / 60000
        return if (m < 1) "just now" else if (m < 60) "$m min ago" else if (m < 1440) "${m / 60} h ago" else "${m / 1440} d ago"
    }

    /** Blocking. Reads the three tables; each one is kept if the others fail. Call from a background thread. */
    fun sync(c: android.content.Context): String {
        if (!Zite.hasKey()) return "Add your Zite key in Settings > Zite"
        if (!c.online()) return "Offline: showing the last copy"
        synchronized(this) {
            if (syncing) return "Sync already running"
            syncing = true
        }
        try {
            val old = Store.obj(STORE)
            val gen = Store.writeGeneration
            val o = JSONObject()
            val fails = ArrayList<String>()
            fun grab(key: String, table: String) {
                try {
                    val arr = JSONArray()
                    Zite.listAll(table).forEach { rec ->
                        // handwriting / annotation JSON can be megabytes; the home notebook never shows it
                        rec.optJSONObject("fields")?.let { fl ->
                            for (k in listOf("Persistent Question Annotations (JSON)", "Geography Annotation Layer (JSON)", "Handwriting Stroke Data (JSON)", "fm7smHu5sp6", "fr112aGU4TE", "f3PpVwrtXbc")) fl.remove(k)
                        }
                        arr.put(rec)
                    }
                    o.put(key, arr)
                } catch (e: Exception) {
                    Log.e("notebook-$key", e)
                    fails.add(key)
                    old.optJSONArray(key)?.let { o.put(key, it) }
                }
            }
            grab("hl", T_HL)
            grab("wrong", T_WRONG)
            grab("notes", T_NOTES)
            if (fails.size < 3) o.put("at", System.currentTimeMillis()) else o.put("at", old.optLong("at", 0L))
            Store.saveObj(STORE, o, gen)
            synchronized(this) { memo = null }
            lastTry = System.currentTimeMillis()
            return if (fails.isEmpty()) "Notebook synced" else "Partly synced (" + fails.joinToString() + " failed)"
        } catch (e: Exception) {
            Log.e("notebook", e)
            return "Sync failed: " + (e.message ?: "error")
        } finally {
            syncing = false
        }
    }

    /** Live-ish: re-reads at most every 90 seconds while the card or page is on screen. */
    fun refreshIfStale(c: android.content.Context, force: Boolean = false, done: ((String) -> Unit)? = null) {
        if (!force && System.currentTimeMillis() - lastTry < 90_000L) return
        lastTry = System.currentTimeMillis()
        Thread {
            val m = sync(c.applicationContext)
            if (done != null) android.os.Handler(android.os.Looper.getMainLooper()).post { done(m) }
        }.start()
    }

    // ---------------- home card ----------------
    fun card(h: Host): View {
        val c = h.act
        val card = Card(c)
        var tab = Store.i("nb_tab", 0)
        val (nh, nw, nn) = counts()
        card.addView(c.cardHeader("note", "Notebook (Zite)", T.plum, c.pill("Open", "chev", true, T.plum) { open(c) }))
        val chips = c.hbox()
        chips.addView(PyqUi.chip(c, "$nh highlights", T.amber, true))
        chips.addView(PyqUi.chip(c, "$nw wrong bank", T.danger, true), lpm(-2, -2, 6, 0, 0, 0))
        chips.addView(PyqUi.chip(c, "$nn notes", T.teal, true), lpm(-2, -2, 6, 0, 0, 0))
        card.addView(c.chipRow(chips), lp(-1, -2, 8))
        val status = c.text("Live from Zite - " + ago(), 10.5f, 1, T.text3)
        val holder = c.vbox()
        fun draw() {
            holder.removeAllViews()
            val list = items().filter { it.kind == tab }.take(3)
            if (list.isEmpty()) holder.addView(c.emptyNote(if (lastOk() == 0L) "Syncing your notebook..." else "Nothing here yet"))
            list.forEach { holder.addView(row(c, it), lp(-1, -2, 5)) }
            status.text = "Live from Zite - " + ago()
        }
        card.addView(
            Segmented(c, listOf("Highlights", "Wrong bank", "Notes"), tab) {
                tab = it
                Store.put("nb_tab", it)
                draw()
            },
            lp(-2, -2, 8),
        )
        card.addView(holder, lp(-1, -2, 8))
        card.addView(status, lp(-2, -2, 6))
        draw()
        card.whileAttached(60_000L) {
            refreshIfStale(c) { draw() }
        }
        return card
    }

    private fun row(c: Activity, it: Item, onTap: (() -> Unit)? = null): View {
        val v = c.hbox()
        v.padDp(10, 9, 10, 9)
        v.background = T.round(T.withAlpha(it.color, 0.12f), 12)
        v.addView(View(c).apply { background = T.round(it.color, 3) }, LinearLayout.LayoutParams(T.dp(4), -1).apply { marginEnd = T.dp(10) })
        val col = c.vbox()
        col.addView(c.text(it.title, 13.5f, 2, T.text, 3))
        if (it.chips.isNotEmpty()) col.addView(c.chipRow(*it.chips.take(3).map { (l, k) -> PyqUi.chip(c, l, k) }.toTypedArray()), lp(-1, -2, 5))
        if (it.subject.isNotBlank()) col.addView(c.text(it.subject, 11f, 1, T.text3, 1), lp(-2, -2, 3))
        v.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        v.tap { if (onTap != null) onTap() else read(c, it) }
        return v
    }

    // ---------------- reader ----------------
    fun read(a: Activity, it: Item) {
        val box = a.vbox()
        box.padDp(18, 6, 18, 6)
        box.addView(PyqUi.chip(a, KIND[it.kind], it.color, true))
        if (it.subject.isNotBlank()) box.addView(a.text(it.subject, 12f, 2, T.textAccent(it.color)), lp(-2, -2, 8))
        if (it.chips.isNotEmpty()) box.addView(a.chipRow(*it.chips.map { (l, k) -> PyqUi.chip(a, l, k) }.toTypedArray()), lp(-1, -2, 8))
        box.addView(a.text(it.title, 16f, 3, T.text).apply { setTextIsSelectable(true) }, lp(-1, -2, 10))
        if (it.kind != 0 && it.body.isNotBlank() && it.body != it.title) box.addView(a.text(it.body, 14f, 1, T.text2).apply { setTextIsSelectable(true) }, lp(-1, -2, 10))
        if (it.note.isNotBlank()) {
            box.addView(a.text("Note", 12f, 3, T.text2), lp(-2, -2, 12))
            box.addView(a.text(it.note, 14f, 1, T.text).apply { setTextIsSelectable(true) }, lp(-1, -2, 4))
        }
        if (it.source.isNotBlank()) box.addView(a.text("Source: " + it.source, 11.5f, 1, T.text3), lp(-2, -2, 12))
        if (it.at > 0) box.addView(a.text(java.time.Instant.ofEpochMilli(it.at).atZone(Repo.zone()).toLocalDate().toString(), 11.5f, 1, T.text3), lp(-2, -2, 4))
        val acts = a.hbox()
        if (it.kind == 1) {
            acts.addView(
                a.pill("Add to Revise today", "refresh", true, T.rose) {
                    if (Store.rows("revisions").none { r -> r.optString("topic") == it.title }) {
                        Repo.addRevision(it.title)
                        a.toast("Added to Revise today")
                    } else {
                        a.toast("Already in Revise today")
                    }
                },
            )
        }
        acts.addView(
            a.pill("Copy", "note", false, it.color) {
                val cm = a.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("notebook", it.title + (if (it.note.isNotBlank()) "\n" + it.note else "")))
                a.toast("Copied")
            },
            lpm(-2, -2, if (it.kind == 1) 8 else 0, 0, 0, 0),
        )
        box.addView(a.chipRow(acts), lp(-1, -2, 14))
        Dlg.view(a, KIND[it.kind], box)
    }

    // ---------------- full page ----------------
    fun open(a: Activity) {
        val d = Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar)
        d.window?.setBackgroundDrawable(ColorDrawable(T.page))
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val root = a.vbox()
        root.setBackgroundColor(T.page)
        root.padDp(14, 28, 14, 8)
        val bar = a.hbox()
        bar.addView(a.text("Notebook", 24f, 3, T.text), LinearLayout.LayoutParams(0, -2, 1f))
        val sync = a.pill("Sync", "refresh", false, T.plum) { }
        bar.addView(sync, lpm(-2, -2, 0, 0, 8, 0))
        bar.addView(a.pill("Close", "check", true, T.plum) { d.dismiss() })
        root.addView(bar, lp(-1, -2, 4))
        val status = a.text("", 11f, 1, T.text3)
        root.addView(status, lp(-2, -2, 6))
        val search = Dlg.field(a, "Search text, subject, tag or note")
        search.isSingleLine = true
        root.addView(search, lp(-1, -2, 4))
        var filter = 0
        var query = ""
        val list = a.vbox()
        val info = a.text("", 11.5f, 2, T.text2)
        val names = listOf("All", "Highlights", "Wrong bank", "Notes", "Bookmarked")
        fun draw() {
            list.removeAllViews()
            val all = items()
            val shown =
                all.filter {
                    when (filter) {
                        1 -> it.kind == 0
                        2 -> it.kind == 1
                        3 -> it.kind == 2
                        4 -> it.bookmarked
                        else -> true
                    } && (query.isBlank() || (it.title + " " + it.body + " " + it.note + " " + it.subject + " " + it.chips.joinToString(" ") { c -> c.first }).contains(query, true))
                }
            info.text = "${shown.size} of ${all.size} items  -  " + ago()
            status.text = if (Notebook.syncing) "Syncing..." else "Live from Zite, updates while this page is open"
            if (shown.isEmpty()) list.addView(a.emptyNote(if (all.isEmpty()) "Nothing synced yet. Tap Sync." else "No match"))
            shown.take(300).forEach {
                list.addView(row(a, it), lp(-1, -2, 6))
            }
            if (shown.size > 300) list.addView(a.text("Showing the newest 300. Use search to narrow.", 11.5f, 0, T.text3), lp(-2, -2, 6))
        }
        root.addView(a.chipRow(Segmented(a, names, 0) { filter = it; draw() }), lp(-1, -2, 6))
        root.addView(info, lp(-2, -2, 6))
        val sv = ScrollView(a)
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        search.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}

                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}

                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    draw()
                }
            },
        )
        sync.tap { refreshIfStale(a, true) { m -> a.toast(m); draw() }; status.text = "Syncing..." }
        draw()
        refreshIfStale(a, true) { draw() }
        d.setContentView(root)
        // keep it live while open
        val live = object : Runnable {
            override fun run() {
                if (!d.isShowing || a.isFinishing || a.isDestroyed) { d.dismiss(); return }
                refreshIfStale(a) { if (d.isShowing) draw() }
                root.postDelayed(this, 60_000L)
            }
        }
        root.postDelayed(live, 60_000L)
        d.setOnDismissListener { root.removeCallbacks(live) }
        d.show()
    }
}
