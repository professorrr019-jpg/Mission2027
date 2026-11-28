package com.mission.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.time.LocalDate

class AppEntry(val label: String, val pkg: String, val cn: ComponentName, val icon: Drawable)

object Apps {
    @Volatile var list: List<AppEntry> = emptyList()
    var iconCacheClear: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    fun hidden(): Set<String> = Store.stringList("hidden_apps").toSet()

    fun study(): Set<String> = Store.stringList("study_apps").toSet()

    fun pins(): List<String> = Store.stringList("pins")

    fun toggleList(
        key: String,
        pkg: String,
    ) {
        val l = Store.stringList(key).toMutableList()
        if (!l.remove(pkg)) l.add(pkg)
        Store.setStringList(key, l)
        Store.changed()
    }

    /** Drawer group: 2 Social, 3 Media, 4 Tools, 5 Google, 6 Other. */
    fun group(e: AppEntry): Int {
        val k = (e.pkg + " " + e.label).lowercase()
        fun has(vararg w: String) = w.any { k.contains(it) }
        return when {
            has("whatsapp", "telegram", "instagram", "facebook", "twitter", "snapchat", "linkedin", "reddit", "discord", "signal", "sharechat", "messenger", "mms", "contacts", "dialer", "message") -> 2
            has("youtube", "music", "spotify", "netflix", "hotstar", "gallery", "photo", "camera", "video", "player", "podcast", "jio", "gaana", "wynk", "prime", "mxplayer") -> 3
            has("google", "gmail", "chrome", "maps", "drive", "bard", "gms") -> 5
            has("setting", "calculator", "clock", "file", "scanner", "note", "flexcil", "pdf", "docs", "sheets", "cleaner", "security", "backup", "browser", "weather", "recorder", "compass", "translate", "excel", "word", "office", "miui", "xiaomi", "mi.") -> 4
            else -> 6
        }
    }

    fun byPkg(p: String) = list.firstOrNull { it.pkg == p }

    fun load(
        c: Context,
        done: () -> Unit,
    ) {
        Thread {
            try {
                val la = c.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
                val out =
                    la.getActivityList(null, Process.myUserHandle()).filter { it.applicationInfo.packageName != c.packageName }
                        .map {
                            val icon = it.getIcon(0)
                            AppEntry(
                                it.label.toString(),
                                it.applicationInfo.packageName,
                                it.componentName,
                                IconPacks.icon(c, it.componentName, icon),
                            )
                        }.sortedBy { it.label.lowercase() }
                list = out
            } catch (e: Exception) {
                Log.e("apps", e)
            }
            main.post(done)
        }.start()
    }

    /** Packages usable while a focus session is running. */
    fun allowedInFocus(
        c: Context,
        pkg: String,
    ): Boolean {
        if (pkg in study() || pkg in pins() || pkg == c.packageName) return true
        val ess =
            setOf("com.android.settings", "com.miui.securitycenter", "com.android.deskclock", "com.google.android.deskclock", "com.android.calculator2", "com.miui.calculator", "com.mi.android.globalFileexplorer", "com.google.android.apps.docs", "com.google.android.apps.bard", "com.openai.chatgpt", "com.flexcil.flexcilnote")
        return pkg in ess
    }

    fun launch(
        a: Activity,
        pkg: String,
        mode: String = "normal",
    ) {
        if (Slot.strictOn() && !Slot.allowed(a, pkg)) {
            a.toast("Strict focus: only study apps and pinned apps. Use the code on the block screen for a mock test break.")
            return
        }
        if (Focus.active() && !allowedInFocus(a, pkg)) {
            a.toast("Focus session running - ${Focus.left() / 60} min left")
            return
        }
        LauncherRecents.record(pkg)
        LauncherHaptics.tap(a.window.decorView)
        val go = { Guard.check(a, pkg) { doLaunch(a, pkg, if (mode == "normal") Store.s("open_mode", "normal") else mode) } }
        AppLock.require(a, pkg, go)
    }

    private fun doLaunch(
        a: Activity,
        pkg: String,
        mode: String,
    ) {
        val e = byPkg(pkg)
        try {
            val cn = e?.cn ?: a.packageManager.getLaunchIntentForPackage(pkg)?.component ?: return
            if (mode == "normal") {
                try {
                    (
                        a.getSystemService(
                            Context.LAUNCHER_APPS_SERVICE,
                        ) as LauncherApps
                    ).startMainActivity(cn, Process.myUserHandle(), null, null)
                    return
                } catch (x: Exception) { Log.e("apps", x) }
                a.startActivity(
                    Intent(
                        Intent.ACTION_MAIN,
                    ).addCategory(
                        Intent.CATEGORY_LAUNCHER,
                    ).setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                )
            } else {
                val i =
                    Intent(
                        Intent.ACTION_MAIN,
                    ).addCategory(
                        Intent.CATEGORY_LAUNCHER,
                    ).setComponent(
                        cn,
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                val o = ActivityOptions.makeBasic()
                if (mode == "float") {
                    val dm = a.resources.displayMetrics
                    val w = (dm.widthPixels * 0.58f).toInt()
                    val h = (dm.heightPixels * 0.72f).toInt()
                    val l = (dm.widthPixels - w) / 2
                    val t = (dm.heightPixels - h) / 3
                    o.setLaunchBounds(Rect(l, t, l + w, t + h))
                }
                a.startActivity(i, o.toBundle())
            }
        } catch (x: Exception) {
            a.toast("Cannot open this app")
        }
    }

    fun info(
        a: Activity,
        pkg: String,
    ) {
        try {
            a.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) { Log.e("apps", e) }
    }

    fun uninstall(
        a: Activity,
        pkg: String,
    ) {
        try {
            a.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        } catch (e: Exception) { Log.e("apps", e) }
    }
}

object AppLock {
    fun require(a: Activity, pkg: String, go: () -> Unit) {
        if (!FeatureRegistry.enabled("x40_app_lock") || pkg !in Store.stringList("locked_apps")) {
            go()
            return
        }
        if (!Pin.isSet()) {
            a.toast("Set a launcher PIN before locking apps")
            return
        }
        if (Pin.unlocked()) {
            go()
        } else if (a is MainActivity) {
            a.gate(go)
        } else {
            a.toast("Unlock the launcher before opening this app")
        }
    }
}

object Usage {
    fun granted(c: Context): Boolean {
        return try {
            val ao = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    /** Apps that count as distraction while the study timer runs (editable list + safe defaults). */
    val DEFAULT_DISTRACT =
        listOf(
            "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.spotify.music", "com.netflix.mediaclient",
            "com.amazon.avod.thirdpartyclient", "in.startv.hotstar", "com.jio.media.jiobeats", "com.gaana", "com.bsbportal.music",
            "com.instagram.android", "com.facebook.katana", "com.snapchat.android", "com.zhiliaoapp.musically", "in.mohalla.sharechat",
            "com.twitter.android", "com.reddit.frontpage", "com.miui.videoplayer", "com.mi.android.globalFileexplorer.nomedia",
        )

    fun distraction(): Set<String> {
        val s = (Notifs.block() + Store.stringList("distraction_apps") + DEFAULT_DISTRACT).toMutableSet()
        if (Store.b("yt_counts_study")) {
            s.remove("com.google.android.youtube")
        }
        s.removeAll(Apps.study())
        return s
    }

    /** Foreground package right now: honours pause/stop events and screen-off, so a locked screen is not "still in YouTube". */
    fun foregroundPackage(c: Context): String? {
        if (!granted(c)) return null
        try {
            val now = System.currentTimeMillis()
            val manager = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val events = manager.queryEvents((now - 30 * 60 * 1000L).coerceAtLeast(0L), now)
            val event = android.app.usage.UsageEvents.Event()
            var cur: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED, android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND -> cur = event.packageName
                    android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED, android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED,
                    android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND,
                    -> if (event.packageName == cur) cur = null
                    16, 17 -> cur = null // SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN
                }
            }
            return cur
        } catch (e: Exception) {
            Log.e("usage-foreground", e)
            return null
        }
    }

    /** Real foreground time per app since local midnight: RESUMED..PAUSED pairs, never the overlapping daily/weekly buckets. */
    fun today(c: Context): Map<String, Long> = on(c, LocalDate.now(Repo.zone()))

    /** Same for any day still kept by Android (about the last 7 to 10 days). */
    private val cache = HashMap<LocalDate, Pair<Long, Map<String, Long>>>()

    /** Cached: today for 20 s, past days for an hour. Keeps card redraws from re-reading the whole event log. */
    @Synchronized
    fun on(c: Context, day: LocalDate): Map<String, Long> {
        val now = System.currentTimeMillis()
        val ttl = if (day == LocalDate.now(Repo.zone())) 20_000L else 3_600_000L
        cache[day]?.let { if (now - it.first < ttl) return it.second }
        val r = read(c, day)
        if (cache.size > 12) cache.clear()
        cache[day] = now to r
        return r
    }

    private fun read(c: Context, day: LocalDate): Map<String, Long> {
        return try {
            val um = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val isToday = day == LocalDate.now(Repo.zone())
            val now = if (isToday) System.currentTimeMillis() else Repo.startOf(day.plusDays(1))
            val start = Repo.startOf(day)
            val ev = um.queryEvents(start, now)
            val e = android.app.usage.UsageEvents.Event()
            val open = HashMap<String, Long>()
            val total = HashMap<String, Long>()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                val key = e.packageName + "/" + (e.className ?: "")
                when (e.eventType) {
                    android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED -> open[key] = e.timeStamp
                    android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED, android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val t0 = open.remove(key)
                        if (t0 != null && e.timeStamp > t0) total[e.packageName] = (total[e.packageName] ?: 0L) + (e.timeStamp - t0)
                    }
                    16, 17 -> {
                        // screen off / keyguard: close everything that is still open
                        open.forEach { (k, t0) -> val pkg = k.substringBefore('/'); if (e.timeStamp > t0) total[pkg] = (total[pkg] ?: 0L) + (e.timeStamp - t0) }
                        open.clear()
                    }
                }
            }
            open.forEach { (k, t0) -> val pkg = k.substringBefore('/'); if (now > t0) total[pkg] = (total[pkg] ?: 0L) + (now - t0) }
            val skip = setOf(c.packageName, "com.android.systemui", "com.miui.home", "com.mi.android.globallauncher")
            total.filter { it.value > 30000 && it.key !in skip }
        } catch (e: Exception) {
            Log.e("usage-today", e)
            emptyMap()
        }
    }

    fun openSettings(c: Context) {
        try {
            c.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { Log.e("apps", e) }
    }
}

/** Full-screen app drawer: search (Enter opens the first hit), All/Study tabs, A-Z index, long-press actions. */
class DrawerView(val a: Activity, val onClose: () -> Unit) : FrameLayout(a) {
    private var tab = 0
    private var query = ""
    private var folderFilter = ""
    private var shown: List<AppEntry> = emptyList()
    private val grid = GridView(a)
    private val extra = a.vbox()
    private val search: EditText
    private val adapter =
        object : BaseAdapter() {
            override fun getCount() = shown.size

            override fun getItem(p: Int) = shown[p]

            override fun getItemId(p: Int) = p.toLong()

            override fun getView(
                p: Int,
                cv: View?,
                parent: ViewGroup?,
            ): View {
                val e = shown[p]
                val cell =
                    (cv as? LinearLayout) ?: a.vbox().apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        padDp(4, 10, 4, 6)
                        val icon = ImageView(a).apply { id = View.generateViewId() }
                        val label =
                            a.text("", 11f, 1, T.text, 1).apply {
                                id = View.generateViewId()
                                gravity = Gravity.CENTER
                            }
                        addView(icon, LinearLayout.LayoutParams(T.dp(Store.i("drawer_icon", 30)), T.dp(Store.i("drawer_icon", 30))))
                        addView(label, lp(-1, -2, 6))
                        tag = listOf(icon, label)
                    }
                val views = cell.tag as? List<*>
                (views?.getOrNull(0) as? ImageView)?.setImageDrawable(e.icon)
                (views?.getOrNull(1) as? TextView)?.apply {
                    text = e.label
                    visibility = if (Store.b("drawer_labels", true)) View.VISIBLE else View.GONE
                }
                return cell
            }
        }

    init {
        setBackgroundColor(T.page)
        isClickable = true
        val col = a.vbox()
        col.setPadding(T.dp(26), T.dp(26), T.dp(26), 0)
        val top = a.hbox()
        search =
            EditText(a).apply {
                hint = "Search apps"
                setHintTextColor(T.text3)
                setTextColor(T.text)
                textSize = 15f * T.ts
                typeface = T.font(1)
                background = T.round(T.inset, 16)
                padDp(16, 12, 16, 12)
                setSingleLine()
                imeOptions = EditorInfo.IME_ACTION_GO
                addTextChangedListener(
                    object : TextWatcher {
                        override fun afterTextChanged(s: Editable?) {
                            query = s.toString().trim()
                            refresh()
                        }

                        override fun beforeTextChanged(
                            s: CharSequence?,
                            st: Int,
                            c: Int,
                            af: Int,
                        ) {}

                        override fun onTextChanged(
                            s: CharSequence?,
                            st: Int,
                            b: Int,
                            c: Int,
                        ) {}
                    },
                )
                setOnEditorActionListener { _, id, ev ->
                    if (id == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) {
                        if (query.isNotBlank()) SearchHistory.add(query)
                        shown.firstOrNull()?.let { open(it.pkg) }
                        true
                    } else {
                        false
                    }
                }
            }
        top.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(a.hspace(10))
        top.addView(a.iconBtn("close", T.text2, 44) { close() })
        col.addView(top)
        col.addView(
            Segmented(
                a,
                listOf("All", "Study", "Social", "Media", "Tools", "Google", "Other", "Recent", "Hidden", "Folders"),
                0,
            ) {
                tab = it
                if (tab == 9) {
                    val names = AppFolders.names()
                    if (names.isEmpty()) {
                        folderFilter = ""
                        a.toast("Create a folder from an app's long-press menu")
                        tab = 0
                        refresh()
                    } else {
                        Dlg.choose(a, "Open folder", names) { index ->
                            folderFilter = names[index]
                            refresh()
                        }
                    }
                } else {
                    folderFilter = ""
                    refresh()
                }
            },
            lp(-2, -2, 12),
        )
        col.addView(extra, lp(-1, -2, 8))
        val body = a.hbox(false)
        grid.apply {
            numColumns =
                Store.i("drawer_cols", 0).let {
                    if (it in 3..16) {
                        it
                    } else {
                        // automatic: as many columns as fit icon + label comfortably
                        val widthDp = a.resources.configuration.screenWidthDp - 52f
                        (widthDp / (Store.i("drawer_icon", 30) + 34)).toInt().coerceIn(4, 14)
                    }
                }
            verticalSpacing = T.dp(6)
            selector = android.graphics.drawable.ColorDrawable(0)
            overScrollMode = View.OVER_SCROLL_NEVER
            adapter = this@DrawerView.adapter
            setOnItemClickListener { _, _, p, _ -> open(shown[p].pkg) }
            setOnItemLongClickListener { _, _, p, _ ->
                menu(shown[p])
                true
            }
            clipToPadding = false
            setPadding(0, T.dp(8), 0, T.dp(40))
            isVerticalScrollBarEnabled = false
        }
        body.addView(grid, LinearLayout.LayoutParams(0, -1, 1f))
        body.addView(azIndex(), LinearLayout.LayoutParams(T.dp(24), -1))
        col.addView(body, lp(-1, 0, 6, 1f))
        addView(col, LayoutParams(-1, -1))
        refresh()
    }

    private fun azIndex(): View {
        val v = a.vbox().apply { gravity = Gravity.CENTER }
        "#ABCDEFGHIJKLMNOPQRSTUVWXYZ".forEach {
                ch ->
            v.addView(a.text(ch.toString(), 9.5f, 2, T.text3).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        v.setOnTouchListener { _, e ->
            val i = ((e.y / v.height) * 27).toInt().coerceIn(0, 26)
            val ch = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ"[i]
            val idx = shown.indexOfFirst { if (ch == '#') it.label.firstOrNull()?.isLetter() != true else it.label.uppercase().startsWith(ch) }
            if (idx >= 0) grid.setSelection(idx)
            true
        }
        return v
    }

    fun refresh() {
        val all = Apps.list
        val hid = Apps.hidden()
        val study = Apps.study()
        var l =
            when (tab) {
                1 -> all.filter { it.pkg in study && it.pkg !in hid }
                7 -> all.filter { it.pkg !in hid }.sortedBy { entry ->
                    LauncherRecents.packages().indexOf(entry.pkg).let { index -> if (index < 0) 100 else index }
                }
                8 -> all.filter { it.pkg in hid }
                9 -> all.filter { it.pkg !in hid && AppFolders.name(it.pkg).equals(folderFilter, ignoreCase = true) }
                in 2..6 -> all.filter { it.pkg !in hid && Apps.group(it) == tab }
                else -> all.filter { it.pkg !in hid }
            }
        if (Focus.active()) l = l.filter { Apps.allowedInFocus(a, it.pkg) }
        if (Slot.strictOn()) l = l.filter { Slot.allowed(a, it.pkg) }
        if (query.isNotEmpty()) l = l.filter { it.label.contains(query, true) }
        shown = l
        adapter.notifyDataSetChanged()
        universal()
    }

    fun focusSearch(query: String, showKeyboard: Boolean) {
        search.setText(query)
        search.setSelection(search.length())
        search.requestFocus()
        if (showKeyboard) {
            search.post {
                (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    fun goBack(): Boolean {
        if (folderFilter.isNotBlank()) {
            folderFilter = ""
            tab = 9
            refresh()
            return true
        }
        onClose()
        return true
    }

    fun inFolder(): Boolean = folderFilter.isNotBlank()

    /** Notes, tasks and syllabus topics matching the query, shown above the apps. */
    private fun universal() {
        extra.removeAllViews()
        if (query.isBlank()) {
            val history = SearchHistory.entries().take(6)
            if (history.isNotEmpty()) {
                extra.addView(a.text("RECENT SEARCHES", 10f, 2, T.text3), lp(-1, -2, 4))
                history.forEach { value ->
                    extra.addView(
                        a.hbox().apply {
                            padDp(12, 8, 12, 8)
                            background = T.round(T.card, 12)
                            addView(a.text(value, 12.5f, 1, T.text), LinearLayout.LayoutParams(0, -2, 1f))
                            addView(a.icon("chevl", T.text3, 16, 2f))
                            tap {
                                query = value
                                search.setText(value)
                                search.setSelection(value.length)
                            }
                        },
                        lp(-1, -2, 4),
                    )
                }
            }
            return
        }
        if (query.length < 2) return
        Calc.eval(query)?.let { res ->
            extra.addView(
                a.hbox().apply {
                    padDp(14, 10, 14, 10)
                    background = T.round(T.card, 14)
                    addView(a.text(query.trim() + " =", 12.5f, 1, T.text2), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(a.text(res, 17f, 3, T.text))
                    tap {
                        (a.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("result", res))
                        a.toast("Copied $res")
                    }
                },
                lp(-1, -2, 4),
            )
        }

        fun row(
            ic: String,
            tint: Int,
            t: String,
            sub: String,
            f: () -> Unit,
        ) = a.hbox().apply {
            padDp(12, 9, 12, 9)
            background = T.round(T.card, 14)
            addView(a.icon(ic, tint, 18, 1.9f))
            val c2 = a.vbox()
            c2.addView(a.text(t, 13.5f, 1, T.text, 1))
            c2.addView(a.text(sub, 11f, 0, T.text3, 1))
            addView(c2, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = T.dp(10) })
            tap { f() }
        }
        val hits = ArrayList<View>()
        Zite.data(a).syl.forEach {
                s ->
            s.micros.filter { it.name.contains(query, true) }.take(2).forEach {
                    m ->
                hits.add(
                    row("book", T.slate, m.name, "Topic - " + Syl.short(s.name) + " - ask AI") {
                        close()
                        a.startActivity(
                            Intent(
                                a,
                                ChatActivity::class.java,
                            ).putExtra(
                                "q",
                                "Explain " + m.name + " (" + s.name + ") for UPSC Prelims and Mains, with key facts and likely questions.",
                            ),
                        )
                    },
                )
            }
        }
        Store.rows("notes").filter { it.optString("text").contains(query, true) }.take(2).forEach {
                n ->
            hits.add(
                row(
                    "note",
                    T.clay,
                    n.optString("text").take(60),
                    "Note - " + n.optString("date"),
                ) { Dlg.info(a, "Note", n.optString("text")) },
            )
        }
        Repo.allTasks().filter { it.optString("text").contains(query, true) }.take(2).forEach {
                t ->
            hits.add(row("checkc", T.sage, t.optString("text"), "Task - " + t.optString("date")) { close() })
        }
        hits.take(4).forEach { extra.addView(it, lp(-1, -2, 4)) }
        if (Ai.chatEnabled() && (shown.isEmpty() || hits.isNotEmpty() || query.length >= 3)) {
            extra.addView(
                row("sparkle", T.plum, "Ask Mission AI", query) {
                    close()
                    a.startActivity(Intent(a, ChatActivity::class.java).putExtra("q", query))
                },
                lp(-1, -2, 4),
            )
            extra.addView(
                row("search", T.slate, "Search the web", query) {
                    close()
                    try {
                        a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
                    } catch (x: Exception) { Log.e("apps", x) }
                },
                lp(-1, -2, 4),
            )
        }
    }

    private fun open(pkg: String) {
        if (query.isNotBlank()) SearchHistory.add(query)
        close()
        Apps.launch(a, pkg)
    }

    private fun close() {
        (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
        onClose()
    }

    private fun menu(e: AppEntry) {
        val hid = e.pkg in Apps.hidden()
        val st = e.pkg in Apps.study()
        val dis = e.pkg in Notifs.block()
        val sc =
            try {
                val la = a.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
                if (la.hasShortcutHostPermission()) la.getShortcuts(LauncherApps.ShortcutQuery().setPackage(e.pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED), Process.myUserHandle())?.take(4) ?: emptyList() else emptyList()
            } catch (
                x: Exception,
            ) {
                emptyList()
            }
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        sc.forEach {
                s ->
            items.add("> " + (s.shortLabel ?: s.id))
            acts.add {
                close()
                try {
                    (a.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps).startShortcut(s, null, null)
                } catch (
                    x: Exception,
                ) {
                    a.toast("Cannot open shortcut")
                }
            }
        }
        val pinned = e.pkg in Apps.pins()
        items.add(if (pinned) "Unpin from dock" else "Pin to dock")
        acts.add {
            val cur = Apps.pins().toMutableList()
            if (pinned) {
                cur.remove(e.pkg)
                Store.setStringList("pins", cur)
                Store.changed()
                a.toast(e.label + " unpinned")
            } else if (cur.size >= 5) {
                a.toast("Dock is full (5). Unpin one first")
            } else {
                cur.add(e.pkg)
                Store.setStringList("pins", cur)
                Store.changed()
                a.toast(e.label + " pinned to the dock")
            }
        }
        items.add("Open in floating window")
        acts.add {
            close()
            Apps.launch(a, e.pkg, "float")
        }
        items.add("Open in split / adjacent")
        acts.add {
            close()
            Apps.launch(a, e.pkg, "split")
        }
        items.add("Split screen with another app...")
        acts.add {
            val others = Apps.list.filter { it.pkg != e.pkg && it.pkg !in Apps.hidden() }.sortedByDescending { it.pkg in Apps.pins() || it.pkg in Apps.study() }.take(30)
            Dlg.choose(a, e.label + " + ?", others.map { it.label }) { j ->
                close()
                Apps.launch(a, e.pkg, "normal")
                a.window.decorView.postDelayed({ Apps.launch(a, others[j].pkg, "split") }, 900)
            }
        }
        items.add("Daily time limit" + (Guard.limits().optInt(e.pkg, 0).let { if (it > 0) " ($it min)" else "" }))
        acts.add {
            Dlg.input(a, "Daily limit for " + e.label, "minutes, 0 = none", Guard.limits().optInt(e.pkg, 0).toString(), true) { v ->
                v.toIntOrNull()?.let { Guard.setLimit(e.pkg, it) }
                if (!Usage.granted(a)) {
                    a.toast("Grant usage access so limits can work")
                    Usage.openSettings(a)
                }
            }
        }
        items.add(if (dis) "Remove from distraction list" else "Add to distraction list (mute + mindful pause)")
        acts.add {
            val cur = Notifs.block().toMutableSet()
            if (!cur.remove(e.pkg)) cur.add(e.pkg)
            Store.setStringList("block_apps", cur.toList())
            Store.changed()
            a.toast(if (e.pkg in cur) "Added to distraction list" else "Removed")
        }
        items.add("App info")
        acts.add { Apps.info(a, e.pkg) }
        items.add(if (st) "Remove from Study tab" else "Add to Study tab")
        acts.add {
            Apps.toggleList("study_apps", e.pkg)
            refresh()
        }
        val folder = AppFolders.name(e.pkg)
        items.add(if (folder.isBlank()) "Add to folder" else "Move/change folder ($folder)")
        acts.add {
            val names = AppFolders.names()
            val choices =
                if (folder.isBlank()) {
                    names
                } else {
                    listOf("Remove from $folder") + names.filter { it != folder }
                }
            if (choices.isEmpty()) {
                Dlg.input(a, "Folder name", "e.g. UPSC, Work, Social", "") { name ->
                    if (name.isNotBlank()) {
                        AppFolders.set(e.pkg, name)
                        a.toast("Moved to $name")
                        refresh()
                    }
                }
            } else {
                Dlg.choose(a, "Choose folder", choices + "+ New folder") { index ->
                    if (!folder.isBlank() && index == 0) {
                        AppFolders.set(e.pkg, "")
                        a.toast("Removed from folder")
                        refresh()
                    } else if (index == choices.size) {
                        Dlg.input(a, "Folder name", "e.g. UPSC, Work, Social", "") { name ->
                            if (name.isNotBlank()) {
                                AppFolders.set(e.pkg, name)
                                a.toast("Moved to $name")
                                refresh()
                            }
                        }
                    } else {
                        val target = if (folder.isBlank()) choices[index] else choices[index].takeIf { it != "Remove from $folder" }
                        if (!target.isNullOrBlank()) {
                            AppFolders.set(e.pkg, target)
                            a.toast("Moved to $target")
                            refresh()
                        }
                    }
                }
            }
        }
        items.add(if (hid) "Unhide" else "Hide from drawer")
        acts.add {
            Apps.toggleList("hidden_apps", e.pkg)
            refresh()
        }
        items.add("Uninstall")
        acts.add { Apps.uninstall(a, e.pkg) }
        Dlg.choose(a, e.label, items) { i -> acts[i]() }
    }
}
