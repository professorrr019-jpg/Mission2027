package com.mission.launcher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import org.json.JSONObject

/**
 * Study guard: while the timer runs, decides if the video / music on screen is study or time-waste.
 * Reads the media notification title (no screen capture, no accessibility), so YouTube lectures keep the
 * timer alive while songs, vlogs, trailers and reels pause it, stop the playback and push you back to study.
 */
object StudyGuard {
    enum class Verdict { STUDY, FUN, UNKNOWN }

    private val STUDY_WORDS =
        listOf(
            "upsc", "ias", "ips", "civil service", "cse", "prelims", "mains", "pyq", "ncert", "lecture", "class ", "lec ", "chapter", "notes",
            "philosophy", "ethics", "polity", "history", "geography", "economy", "environment", "science", "current affairs", "editorial", "newspaper", "the hindu",
            "drishti", "vision ias", "vajiram", "forum ias", "insights", "iasbaba", "unacademy", "physics wallah", "khan sir", "study", "syllabus", "strategy", "answer writing",
            "mcq", "revision", "concept", "explained", "tutorial", "course", "exam", "optional", "gs ", "gs1", "gs2", "gs3", "gs4", "csat", "essay", "ethics", "kant", "plato",
            "socrates", "aristotle", "hegel", "advaita", "buddhism", "jainism", "sankhya", "yoga", "nyaya", "mimamsa", "वेदांत", "दर्शन", "नीतिशास्त्र", "इतिहास", "भूगोल", "राजव्यवस्था",
            "अर्थव्यवस्था", "पर्यावरण", "करंट अफेयर्स", "संपादकीय", "यूपीएससी", "आईएएस", "व्याख्यान", "क्लास", "नोट्स", "अध्याय", "परीक्षा", "प्रीलिम्स", "मेन्स", "रणनीति",
        )
    private val FUN_WORDS =
        listOf(
            "official video", "lyrics", "lyrical", "song", "songs", "music video", "full song", "audio", "remix", "dj ", "mashup", "jukebox", "bgm", "trailer", "teaser", "movie", "full movie",
            "web series", "episode", "comedy", "funny", "prank", "roast", "vlog", "reaction", "gameplay", "gaming", "bgmi", "free fire", "minecraft", "shorts", "reels", "tiktok", "memes",
            "bollywood", "punjabi", "bhojpuri", "haryanvi", "item song", "romantic", "love story", "ipl", "cricket highlights", "match highlights", "live stream", "celebrity", "gossip", "unboxing",
            "गाना", "गाने", "सॉन्ग", "वीडियो सॉन्ग", "फिल्म", "कॉमेडी", "वायरल", "रील", "ट्रेलर", "भोजपुरी", "पंजाबी",
        )
    private val MUSIC_APPS = setOf("com.google.android.apps.youtube.music", "com.spotify.music", "com.jio.media.jiobeats", "com.gaana", "com.bsbportal.music", "in.startv.hotstar", "com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient")
    const val YT = "com.google.android.youtube"

    fun classify(title: String): Verdict {
        val t = title.lowercase()
        if (t.isBlank()) return Verdict.UNKNOWN
        val study = STUDY_WORDS.count { t.contains(it) }
        val fun_ = FUN_WORDS.count { t.contains(it) }
        return when {
            study > 0 && study >= fun_ -> Verdict.STUDY
            fun_ > 0 -> Verdict.FUN
            else -> Verdict.UNKNOWN
        }
    }

    private val FUN_CHANNELS = listOf("t-series", "zee music", "sony music", "saregama", "tips official", "speed records", "lahari", "yrf", "dharma", "netflix", "hotstar", "mrbeast", "carryminati", "bb ki vaines", "elvish", "triggered insaan", "t series", "vevo", "- topic")
    private val STUDY_CHANNELS = listOf("drishti", "vision ias", "vajiram", "forum", "insights", "iasbaba", "unacademy", "physics wallah", "khan global", "study iq", "studyiq", "next ias", "shankar ias", "tathastu", "ias", "upsc", "ncert", "nptel", "crash course", "khan academy", "ted-ed", "the hindu", "sansad", "rajya sabha", "lok sabha", "prasar bharati", "dd news")
    /** Browsers and video players: judged by what they are playing, whichever app it is. */
    private val PLAYERS = setOf("com.android.chrome", "org.mozilla.firefox", "com.brave.browser", "com.microsoft.emmx", "com.opera.browser", "com.mi.globalbrowser", "com.android.browser", "org.videolan.vlc", "com.mxtech.videoplayer.ad", "com.miui.videoplayer", "org.telegram.messenger", "com.whatsapp", "com.instagram.android", "com.facebook.katana")

    /** Verdict from the media session: title + channel decide; music / OTT apps are always time-waste. */
    fun verdict(pkg: String, title: String, artist: String = ""): Verdict {
        if (allowed(title)) return Verdict.STUDY
        if (pkg in MUSIC_APPS) return Verdict.FUN
        if (pkg != YT && pkg !in PLAYERS) return Verdict.UNKNOWN
        val ch = artist.lowercase()
        val byTitle = classify(title)
        if (STUDY_CHANNELS.any { ch.contains(it) } && byTitle != Verdict.FUN) return Verdict.STUDY
        if (FUN_CHANNELS.any { ch.contains(it) } && byTitle != Verdict.STUDY) return Verdict.FUN
        return byTitle
    }

    fun isVideoApp(pkg: String) = pkg == YT || (pkg in PLAYERS && pkg != "org.telegram.messenger" && pkg != "com.whatsapp" && pkg != "com.instagram.android" && pkg != "com.facebook.katana")

    /** What is playing right now for the app in front (or any app playing in the background): the most relevant media session. */
    fun current(fg: String): Notifs.Companion.Media? {
        val all = Notifs.media()
        val mine = all.firstOrNull { it.pkg == fg && (it.playing || it.title.isNotBlank()) }
        if (mine != null) return mine
        // background audio (a song playing while another app is open) still counts as time-waste
        return all.firstOrNull { it.playing && (it.pkg in MUSIC_APPS || it.pkg == YT) }
    }

    private val inflight = java.util.Collections.synchronizedSet(HashSet<String>())
    @Volatile private var aiFailAt = 0L

    /**
     * AI second opinion for things the keyword lists cannot judge (unknown video titles, unknown apps).
     * Returns the cached verdict at once, or null while the answer is fetched in the background (one request per item, cached forever).
     */
    fun ai(kind: String, text: String): Verdict? {
        val key = "gai_" + kind + text.lowercase().trim().take(120).hashCode()
        when (Store.s(key)) {
            "S" -> return Verdict.STUDY
            "W" -> return Verdict.FUN
        }
        if (!Store.b("guard_ai", true) || !Ai.ready() || text.isBlank()) return null
        if (System.currentTimeMillis() - aiFailAt < 120_000L || !inflight.add(key)) return null
        Thread {
            try {
                val q =
                    if (kind == "app") {
                        "A UPSC aspirant is in study-timer mode. Is the Android app named '" + text + "' normally used for studying (study tools, notes, PDF/docs readers, dictionary, calculator, AI assistants, file managers, browsers, news-for-learning, Telegram/WhatsApp) or is it time-wasting (games, shopping, social media, entertainment, dating, betting, short videos)? Reply with exactly one word: STUDY or WASTE."
                    } else {
                        "A UPSC CSE aspirant (Philosophy optional) has the study timer running. Is this YouTube/video item useful for UPSC study (lectures, current affairs, polity, history, geography, economy, ethics, philosophy, essay, answer writing, syllabus explainers) or entertainment / time-waste (songs, gaming, comedy, talk shows, movies, vlogs, gossip, reaction, sports)? Item: '" + text + "'. Reply with exactly one word: STUDY or WASTE."
                    }
                val r = Ai.oneShot(Store.app, q).uppercase()
                when {
                    r.contains("WASTE") -> Store.put(key, "W")
                    r.contains("STUDY") -> Store.put(key, "S")
                }
            } catch (e: Exception) {
                aiFailAt = System.currentTimeMillis()
                Log.e("guard-ai", e)
            } finally {
                inflight.remove(key)
            }
        }.start()
        return null
    }

    fun enabled() = Store.b("guard_on", true) && !Store.b("hands_off", false)

    fun closes() = Store.b("guard_close", false)

    fun strict() = Store.b("guard_strict", true)

    fun allowed(title: String) = title.isNotBlank() && Store.stringList("guard_allow").contains(title.lowercase().take(80))

    fun allow(title: String) {
        if (title.isBlank()) return
        val l = Store.stringList("guard_allow").toMutableList()
        l.add(title.lowercase().take(80))
        Store.setStringList("guard_allow", l.takeLast(60))
    }

    private val CHAT = listOf("whatsapp", "telegram", "messag", "mms", "contacts", "dialer", "phone", "signal", "gmail", "mail")

    /** Social and media apps that are not on the study list: the timer must not run while they are in front. */
    fun nonStudyApp(pkg: String): Boolean {
        if (pkg in Apps.study()) return false
        val e = Apps.byPkg(pkg) ?: return false
        val k = (e.pkg + " " + e.label).lowercase()
        if (CHAT.any { k.contains(it) }) return false
        val g = Apps.group(e)
        if (g == 2 || g == 3) return true
        // everything else (games, shopping, unknown apps): ask the AI once, remember the answer
        if (pkg == Store.app.packageName || pkg.startsWith("com.android") || pkg.startsWith("com.miui") || pkg.startsWith("com.google.android.apps.docs")) return false
        return ai("app", e.label) == Verdict.FUN
    }

    fun limitMin() = Store.i("guard_limit_min", 6).coerceIn(2, 60)

    private val LINES =
        listOf(
            "Yeh study video nahi hai. Wapas padhai par, Surendra.",
            "Rank 300 ke neeche chahiye. Yeh video us raste ka nahi hai.",
            "Abhi block chal raha hai. Timer ruka hai, video band kar diya.",
            "Dobara? Ek kaam kar: ek page padh, phir sochna.",
            "Aaj ki wasted limit paas hai. Seedha padhai par lautna.",
        )

    fun line(strikes: Int) = LINES[(strikes - 1).coerceIn(0, LINES.size - 1)]

    /** Pause only the video that is playing (YouTube stays open); optionally show home after repeated strikes. */
    fun stopPlayback(c: Context, pkg: String, goHome: Boolean) {
        if (!Notifs.pause(pkg)) {
            try {
                val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
            } catch (e: Exception) {
                Log.e("guard-pause", e)
            }
        }
        ActLog.add("guard paused video in " + pkg + if (goHome) " + HOME" else "")
        if (!goHome || Store.b("hands_off", false)) return
        try {
            c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Log.e("guard-home", e)
        }
    }

    fun strikesToday(): Int = if (Store.s("guard_day") == Store.today()) Store.i("guard_strikes") else 0

    fun wasteTodayMs(): Long = if (Store.s("guard_day") == Store.today()) Store.l("guard_waste_ms") else 0L

    private fun rollDay() {
        if (Store.s("guard_day") != Store.today()) {
            Store.put("guard_day", Store.today())
            Store.put("guard_strikes", 0)
            Store.put("guard_waste_ms", 0L)
        }
    }

    fun addWaste(ms: Long) {
        rollDay()
        Store.put("guard_waste_ms", Store.l("guard_waste_ms") + ms)
        Store.put("guard_session_waste_ms", Store.l("guard_session_waste_ms") + ms)
    }

    fun strike(): Int {
        rollDay()
        val n = Store.i("guard_strikes") + 1
        Store.put("guard_strikes", n)
        return n
    }
}

/** Offline-safe log of timer sessions and guard events, pushed to the Zite table "Study Timer Log". */
object ZiteLog {
    private const val TABLE = "t8R3ZcKycr9"
    private const val F_EVENT = "furqDsevGvh"
    private const val F_KIND = "fcekjFe4Ghm"
    private const val F_SUBJ = "feBXTEcFbpM"
    private const val F_TOPIC = "f6JbZArjTjE"
    private const val F_MIN = "fxaZkmLHVD6"
    private const val F_DETAIL = "fqmHhe2sttt"
    private const val F_AT = "fkADAh3uo1G"

    @Volatile private var busy = false

    @Volatile var lastOk = 0L

    fun add(kind: String, event: String, subject: String = "", topic: String = "", mins: Double = 0.0, detail: String = "") {
        try {
            val rows = Store.rows("zlog_out")
            if (rows.size > 300) Store.removeQuiet("zlog_out", rows.take(rows.size - 200).map { it.optString("id") }.toSet())
            Store.add("zlog_out", obj("kind" to kind, "event" to event, "subject" to subject, "topic" to topic, "mins" to mins, "detail" to detail, "at" to System.currentTimeMillis()), notify = false)
        } catch (e: Exception) {
            Log.e("zlog-add", e)
        }
    }

    fun pending() = Store.rows("zlog_out").size

    /** Push queued rows on a worker thread; rows leave the queue only after Zite accepted them. */
    fun flush() {
        if (busy || !Zite.hasKey() || pending() == 0) return
        busy = true
        Thread {
            try {
                val rows = Store.rows("zlog_out").take(25)
                val recs = org.json.JSONArray()
                rows.forEach { r ->
                    val f = JSONObject()
                    f.put(F_EVENT, r.optString("event"))
                    f.put(F_KIND, r.optString("kind"))
                    f.put(F_SUBJ, r.optString("subject"))
                    f.put(F_TOPIC, r.optString("topic"))
                    f.put(F_MIN, r.optDouble("mins", 0.0))
                    f.put(F_DETAIL, r.optString("detail"))
                    f.put(F_AT, java.time.Instant.ofEpochMilli(r.optLong("at")).toString())
                    recs.put(f)
                }
                // Zite bulk create: POST /bases/{db}/tables/{table}/records/bulk with flat records keyed by field id (1-100 per call)
                val body = JSONObject().put("records", recs)
                val r = Zite.post("/bases/${Zite.db()}/tables/$TABLE/records/bulk", body)
                if (r.has("success") && !r.optBoolean("success")) throw Exception("Zite refused the log rows")
                Store.removeQuiet("zlog_out", rows.map { it.optString("id") }.toSet())
                lastOk = System.currentTimeMillis()
                Store.put("zlog_last_ok", lastOk)
            } catch (e: Exception) {
                Store.put("zlog_err", (e.message ?: "error").take(120))
                Log.e("zlog-flush", e)
            } finally {
                busy = false
            }
        }.start()
    }
}

/** Short journal of every time Mission itself pressed Back/Home, stopped apps or blocked one, so "an app closed" can be traced exactly. */
object ActLog {
    private val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)

    fun add(what: String) {
        try {
            val line = fmt.format(java.util.Date()) + " " + what
            val old = Store.s("act_log").split("\n").filter { it.isNotBlank() }
            Store.put("act_log", (old + line).takeLast(25).joinToString("\n"))
        } catch (e: Exception) {
        }
    }

    fun dump(): String = Store.s("act_log").ifBlank { "nothing yet" }
}
