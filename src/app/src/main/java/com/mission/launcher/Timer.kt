package com.mission.launcher

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Study-timer state, persisted so the timer survives process death and reboots. */
data class TimerFinishResult(val wasActive: Boolean, val saved: Boolean, val minutes: Int) {
    val message: String
        get() =
            when {
                !wasActive -> "Timer already stopped"
                saved -> "Saved $minutes min"
                else -> "Session under 30 seconds; not saved"
            }
}

object TimerState {
    fun bringBack(c: Context) = TimerService.bringBack(c)

    const val HEARTBEAT_MS = 15_000L

    fun running() = Store.b("timer_running")

    fun mode() = Store.s("timer_mode", "stopwatch") // stopwatch | pomo

    fun phase() = Store.s("timer_phase", "work") // work | break

    fun subject() = Store.s("timer_subject", "General")

    fun topic() = Store.s("timer_topic")

    fun workMin() = Store.i("pomo_work", 25)

    fun breakMin() = Store.i("pomo_break", 5)

    /** accumulated ms of the current phase including the running segment */
    fun phaseMs(): Long {
        if (!running()) return Store.l("timer_acc")
        val now = System.currentTimeMillis()
        val segment = Store.l("timer_seg")
        val heartbeat = Store.l("timer_heartbeat", segment).coerceAtLeast(segment)
        val end = minOf(now, heartbeat + HEARTBEAT_MS)
        return Store.l("timer_acc") + (end - segment).coerceAtLeast(0L)
    }

    fun active() = Store.b("timer_active")

    fun start(
        subject: String? = null,
        mode: String? = null,
        topic: String? = null,
    ) {
        if (active()) return // never overwrite a running session
        if (subject != null) Store.put("timer_subject", subject)
        if (mode != null) Store.put("timer_mode", mode)
        Store.put("timer_topic", topic.orEmpty())
        val now = System.currentTimeMillis()
        Store.put("timer_active", true)
        Store.put("timer_phase", "work")
        Store.put("timer_acc", 0L)
        Store.put("timer_seg", now)
        Store.put("timer_heartbeat", now)
        Store.put("timer_running", true)
        Store.put("timer_session_start", now)
        Store.put("timer_session_ms", 0L)
        Store.put("guard_session_waste_ms", 0L)
        Store.put("timer_auto_paused", false)
        Store.put("timer_idle_paused", false)
        Store.put("pomo_done", 0)
    }

    fun pause() {
        if (!running()) return
        val now = System.currentTimeMillis()
        Store.put("timer_acc", phaseMs())
        Store.put("timer_heartbeat", now)
        Store.put("timer_running", false)
    }

    fun resume() {
        if (running() || !active()) return
        val now = System.currentTimeMillis()
        Store.put("timer_seg", now)
        Store.put("timer_heartbeat", now)
        Store.put("timer_running", true)
    }

    fun heartbeat(now: Long = System.currentTimeMillis()) {
        val last = Store.l("timer_heartbeat", Store.l("timer_seg"))
        if (running() && now - last >= HEARTBEAT_MS) Store.put("timer_heartbeat", now)
    }

    fun recoverAfterRestart() {
        if (!active() || !running()) return
        val now = System.currentTimeMillis()
        val segment = Store.l("timer_seg")
        val heartbeat = Store.l("timer_heartbeat", segment).coerceAtLeast(segment).coerceAtMost(maxOf(now, segment))
        val credited = (heartbeat - segment).coerceAtLeast(0L)
        Store.put("timer_acc", Store.l("timer_acc") + credited)
        Store.put("timer_seg", now)
        Store.put("timer_heartbeat", now)
    }

    /** credit finished work time to the session total */
    fun bankWork() {
        if (phase() == "work") Store.put("timer_session_ms", Store.l("timer_session_ms") + phaseMs())
    }

    @Synchronized fun finish(save: Boolean): TimerFinishResult {
        if (!active()) return TimerFinishResult(false, false, 0)
        val now = System.currentTimeMillis()
        val totalMs = Store.l("timer_session_ms") + if (phase() == "work") phaseMs() else 0L
        val shouldSave = save && totalMs >= 30_000L
        val minutes = ((totalMs + 30_000L) / 60_000L).toInt()
        val subj0 = subject()
        val topic0 = topic()
        val start0 = Store.l("timer_session_start")
        if (shouldSave) {
            Store.add(
                "sessions",
                obj(
                    "id" to java.util.UUID.randomUUID().toString(),
                    "updatedAt" to now,
                    "deviceId" to Store.s("device_id", java.util.UUID.randomUUID().toString()).also {
                        if (Store.s("device_id").isBlank()) Store.put("device_id", it)
                    },
                    "synced" to false,
                    "start" to Store.l("timer_session_start"),
                    "end" to now,
                    "mins" to minutes,
                    "duration_ms" to totalMs,
                    "subject" to subject(),
                    "topic" to topic(),
                    "kind" to mode(),
                ),
            )
            MissionSyncWorker.syncNow(Store.app)
            ZiteLog.add("session", "$subj0 - ${minutes} min", subj0, topic0, minutes.toDouble(), "mode ${mode()}  waste ${Store.l("guard_session_waste_ms") / 60000} min  strikes today ${StudyGuard.strikesToday()}")
            ZiteLog.flush()
        }
        Store.put("guard_session_waste_ms", 0L)
        Store.put("timer_active", false)
        Store.put("timer_running", false)
        Store.put("timer_acc", 0L)
        Store.put("timer_seg", 0L)
        Store.put("timer_heartbeat", 0L)
        Store.put("timer_session_ms", 0L)
        Store.put("timer_session_start", 0L)
        Store.put("timer_phase", "work")
        Store.put("timer_auto_paused", false)
        Store.put("timer_idle_paused", false)
        Store.put("timer_topic", "")
        if (shouldSave && Store.b("review_after_session", true)) Review.queueSession(subj0, topic0, minutes, start0)
        return TimerFinishResult(true, shouldSave, if (shouldSave) minutes else 0)
    }
}

/** Foreground service that owns the floating timer pill drawn over every app. */
class TimerService : Service() {
    private var discardAsk = 0L

    companion object {
        const val ACT_TOGGLE = "t.toggle"
        const val ACT_STOP = "t.stop"
        const val ACT_BRING = "t.bring"

        /** Puts the floating timer back on screen (position reset) if it was dragged out of view. */
        fun bringBack(c: Context) {
            if (!TimerState.active()) {
                c.toast("No timer is running")
                return
            }
            try {
                c.startForegroundService(Intent(c, TimerService::class.java).setAction(ACT_BRING))
                c.toast("Timer brought back")
            } catch (e: Exception) {
                Log.e("timer-bring", e)
            }
        }

        fun start(c: Context) {
            try {
                Slot.dismiss(c)
                c.startForegroundService(Intent(c, TimerService::class.java))
            } catch (e: Exception) {
                Log.e("timer-start", e)
            }
        }

        fun stop(c: Context) {
            try {
                c.stopService(Intent(c, TimerService::class.java))
            } catch (e: Exception) {
                Log.e("timer-stop", e)
            }
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var pill: LinearLayout? = null
    private var timeV: TextView? = null
    private var dot: View? = null
    private var panel: LinearLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var labelV: TextView? = null
    private var labelBase = ""
    private var expanded = false
    private var infoV: TextView? = null
    private var guardV: TextView? = null
    private var pauseB: LinearLayout? = null
    private var panelV: View? = null
    private var snapAnim: android.animation.ValueAnimator? = null
    private var compactRun: Runnable? = null
    private var barV: GoalBar? = null
    private var detV: View? = null
    private var infoAt = 0L
    private var pulse: android.animation.ObjectAnimator? = null
    private var lastUsageCheck = 0L
    private var lastFlush = 0L
    private var distractedSince = 0L
    private val screenReceiver =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        if (FeatureRegistry.enabled("x13_idle_detection") && TimerState.active() && TimerState.running()) {
                            TimerState.pause()
                            Store.put("timer_idle_paused", true)
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> resumeAfterIdle()
                }
            }
        }
    private val tickR =
        object : Runnable {
            override fun run() {
                tick()
                h.postDelayed(this, 1000)
            }
        }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Boot.ensure(this)
        TimerState.recoverAfterRestart()
        val filter =
            android.content.IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screenReceiver, filter)
    }

    override fun onTimeout(startId: Int) {
        super.onTimeout(startId)
        TimerState.heartbeat()
        shutdown()
    }

    override fun onStartCommand(
        i: Intent?,
        f: Int,
        id: Int,
    ): Int {
        // Android requires startForeground() right after startForegroundService(), even when we stop again.
        try {
            goForeground()
        } catch (e: Exception) {
            Log.e("timer-foreground", e)
        }
        return try {
            when (i?.action) {
                ACT_TOGGLE -> {
                    if (TimerState.running()) TimerState.pause() else TimerState.resume()
                    Store.put("timer_auto_paused", false)
                    Store.put("timer_idle_paused", false)
                }
                ACT_BRING -> {
                    Store.put("timer_x", T.dp(24))
                    Store.put("timer_y", T.dp(120))
                    expanded = false
                    panelV?.visibility = View.GONE
                    lp?.let { l ->
                        l.x = T.dp(24)
                        l.y = T.dp(120)
                        try { Overlay.update(applicationContext, "timer", l) } catch (e: Exception) { Log.e("timer-bring", e) }
                    }
                }
                ACT_STOP -> {
                    android.widget.Toast.makeText(this, TimerState.finish(true).message, android.widget.Toast.LENGTH_LONG).show()
                    shutdown()
                    return START_NOT_STICKY
                }
            }
            if (!TimerState.active()) {
                shutdown()
                return START_NOT_STICKY
            }
            goForeground()
            buildOverlay()
            h.removeCallbacks(tickR)
            h.post(tickR)
            START_STICKY
        } catch (e: Exception) {
            Log.e("timer-service-start", e)
            shutdown()
            START_NOT_STICKY
        }
    }

    private fun goForeground() {
        val n = notif()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                5001,
                n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(5001, n)
        }
    }

    private fun fmt(
        ms: Long,
        countdown: Boolean,
    ): String {
        val s = (if (countdown) ms.coerceAtLeast(0) else ms) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    private fun shownMs(): Pair<Long, Boolean> {
        val ms = TimerState.phaseMs()
        return if (TimerState.mode() == "pomo") {
            val tot = (if (TimerState.phase() == "work") TimerState.workMin() else TimerState.breakMin()) * 60000L
            (tot - ms) to true
        } else {
            ms to false
        }
    }

    private fun notif(): Notification {
        val (ms, cd) = shownMs()
        val open =
            PendingIntent.getActivity(
                this,
                9,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )

        fun a(
            code: Int,
            act: String,
        ) = PendingIntent.getService(
            this,
            code,
            Intent(this, TimerService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val topic = TimerState.topic().takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()
        val icon = android.R.drawable.ic_lock_idle_alarm
        val color =
            when {
                !TimerState.running() -> T.text3
                TimerState.phase() == "work" -> T.sage
                else -> T.amber
            }
        return Notification.Builder(this, CH_TIMER).setSmallIcon(icon).setColor(color).setOngoing(true).setContentIntent(open)
            .setContentTitle((if (TimerState.phase() == "work") "Studying: " else "Break: ") + TimerState.subject() + topic)
            .setContentText(
                fmt(ms, cd) + (if (TimerState.running()) "" else "  (paused)"),
            ).setCategory(Notification.CATEGORY_SERVICE).setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, icon),
                    if (TimerState.running()) "Pause" else "Resume",
                    a(1, ACT_TOGGLE),
                ).build(),
            )
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, icon), "Stop and save", a(2, ACT_STOP)).build())
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, icon), "Show timer", a(3, ACT_BRING)).build()).build()
    }

    private fun tick() {
        if (!TimerState.active()) {
            shutdown()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastUsageCheck >= 3000L) {
            lastUsageCheck = now
            try { autoPauseIfNeeded() } catch (e: Exception) { Log.e("timer-autopause", e) }
        }
        TimerState.heartbeat(now)
        if (now - lastFlush >= 120_000L) {
            lastFlush = now
            ZiteLog.flush()
        }
        try { studyNudges() } catch (e: Exception) { Log.e("timer-nudge", e) }
        val (ms, cd) = shownMs()
        if (TimerState.mode() == "pomo" && TimerState.running() && ms <= 0) phaseDone()
        val (ms2, cd2) = shownMs()
        timeV?.text = fmt(ms2, cd2)
        // show what is on screen right now (Flexcil, PDF, Telegram...) so the timer knows what is being studied
        labelV?.let { lv ->
            val fg = Slot.fgPkg
            val nm = if (fg.isBlank() || fg == packageName) "" else (Apps.byPkg(fg)?.label ?: "")
            val want = if (nm.isBlank()) labelBase else "$labelBase  |  $nm"
            if (lv.text.toString() != want) lv.text = want
        }
        if (detV?.visibility == View.VISIBLE && now - infoAt >= 8000L) {
            infoAt = now
            val goal = Store.i("study_goal_min", 360).coerceAtLeast(30)
            val done = Repo.minutesOn(Targets.today()) + (TimerState.phaseMs() / 60000).toInt()
            val fr = done.toFloat() / goal
            infoV?.text = "Today ${fmtMins(done)}/${fmtMins(goal)}  ${(fr * 100).toInt()}%  |  ${Repo.streak()}d streak"
            guardV?.let { g ->
                val st = Store.s("guard_state")
                val w = StudyGuard.wasteTodayMs() / 60000
                g.text =
                    when {
                        !StudyGuard.enabled() -> "Guard off"
                        st == "study" -> "Study video  -  counting"
                        st == "fun" -> "Time waste  -  paused"
                        st == "unsure" -> "Not study  -  paused"
                        else -> "Guard on  |  waste ${w}m  |  ${StudyGuard.strikesToday()} strikes"
                    }
                g.setTextColor(if (st == "fun" || st == "unsure") 0xFFFF8A80.toInt() else if (st == "study") 0xFF8FD8A8.toInt() else 0xFFA9A398.toInt())
            }
            barV?.update(fr, if (fr >= 1f) T.sage else T.teal)
        }
        pauseB?.let { pb ->
            val want = if (TimerState.running()) "pause" else "play"
            if (pb.tag != want) {
                pb.tag = want
                pb.removeAllViews()
                pb.addView(pb.context.icon(want, 0xFFF8F5F0.toInt(), 16, 2f))
            }
        }
        dot?.background =
            T.round(
                if (!TimerState.running()) {
                    T.text3
                } else if (TimerState.phase() == "work") {
                    T.sage
                } else {
                    T.amber
                },
                8,
            )
        if (now % 5000 < 1000) {
            try {
                nm().notify(5001, notif())
            } catch (e: Exception) {
                Log.e("timer-notification", e)
            }
        }
    }

    private var nudgeMark = 0
    private var nudgeStart = 0L

    private fun nudge(id: Int, title: String, text: String) {
        nm().notify(
            id,
            Notification.Builder(this, CH_INFO).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title).setContentText(text).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, id, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build(),
        )
    }

    /** Stopwatch extras: hour milestones and daily goal reached. */
    private fun studyNudges() {
        if (TimerState.mode() == "pomo" || !TimerState.running()) return
        val (ms, cd) = shownMs()
        if (cd) return
        val min = (ms / 60000L).toInt()
        if (min < nudgeMark) nudgeMark = 0
        if (min == nudgeMark) return
        nudgeMark = min
        if (Store.b("timer_milestones", true) && min > 0 && min % 60 == 0) nudge(5011, (min / 60).toString() + " hour(s) of " + TimerState.subject(), "Keep the flow. Note the topic you just finished.")
        if (Store.b("timer_goal_alert", true)) {
            val goal = Store.i("study_goal_min", 360)
            val today = try { Repo.byDaySubject(listOf(Targets.today())).firstOrNull()?.values?.sum() ?: 0 } catch (e: Exception) { 0 }
            if (goal > 0 && today + min >= goal && Store.s("goal_alert_day") != Store.today()) {
                Store.put("goal_alert_day", Store.today())
                nudge(5012, "Daily goal reached", "$goal minutes of study today. Finish the topic or stop and review.")
            }
        }
    }

    private var guardAt = 0L
    private var unsureAt = 0L
    private var wasteTickAt = 0L

    private fun guardNotify(id: Int, title: String, text: String) = nudge(id, title, text)

    private fun pauseForGuard() {
        if (TimerState.running()) {
            TimerState.pause()
            Store.put("timer_auto_paused", true)
        }
    }

    /** Count non-study time; end the session when the waste limit for it is reached. */
    private fun accrueWaste(wasting: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!wasting) {
            wasteTickAt = 0L
            return
        }
        if (wasteTickAt != 0L) StudyGuard.addWaste((now - wasteTickAt).coerceIn(0L, 10_000L))
        wasteTickAt = now
        val min = Store.l("guard_session_waste_ms") / 60000L
        if (min >= StudyGuard.limitMin() && TimerState.active()) {
            val r = TimerState.finish(true)
            ZiteLog.add("waste", "Session ended: waste limit", TimerState.subject(), "", min.toDouble(), "saved ${r.minutes} min")
            Store.put("guard_session_waste_ms", 0L)
            guardNotify(5031, "Timer band kar diya", "$min min time waste hua. ${r.minutes} min ka study session save hua. Dobara shuru karo jab tayyar ho.")
            shutdown()
        }
    }

    /**
     * Study guard. Returns true when it decided this tick. The timer runs only for study: a study video, a study app or this launcher.
     * Songs / entertainment: pause timer + pause that video only (YouTube stays open). Unknown videos and the YouTube feed: pause timer.
     */
    private fun guardCheck(fg: String): Boolean {
        if (!StudyGuard.enabled() || !TimerState.active()) return false
        val ytFront = fg == StudyGuard.YT
        val media = StudyGuard.current(fg)
        val title = media?.title ?: Notifs.nowPlaying(fg)
        var v = if (media != null) StudyGuard.verdict(media.pkg, media.title, media.artist) else StudyGuard.verdict(fg, title)
        // keywords could not decide: ask the AI (cached; the first tick answers UNKNOWN while it thinks)
        if (v == StudyGuard.Verdict.UNKNOWN && media != null && media.title.isNotBlank() && StudyGuard.isVideoApp(media.pkg)) {
            StudyGuard.ai("video", media.title + " | " + media.artist)?.let { v = it }
        }
        val playing = media?.playing == true
        val now = android.os.SystemClock.elapsedRealtime()
        val state =
            when {
                v == StudyGuard.Verdict.FUN && (playing || ytFront) && (media == null || media.pkg == fg || playing) -> "fun"
                v == StudyGuard.Verdict.STUDY && media != null && (media.pkg == fg || ytFront) -> "study"
                ytFront && StudyGuard.strict() -> "unsure"
                media != null && playing && media.pkg == fg && fg != packageName && StudyGuard.strict() && v == StudyGuard.Verdict.UNKNOWN && media.pkg != "" && StudyGuard.isVideoApp(fg) -> "unsure"
                else -> ""
            }
        Store.put("guard_state", state)
        when (state) {
            "study" -> {
                accrueWaste(false)
                if (!TimerState.running() && Store.b("timer_auto_paused")) {
                    TimerState.resume()
                    Store.put("timer_auto_paused", false)
                }
                return true
            }
            "fun" -> {
                pauseForGuard()
                accrueWaste(true)
                if (now - guardAt >= 45_000L) {
                    guardAt = now
                    val n = StudyGuard.strike()
                    StudyGuard.stopPlayback(this, media?.pkg ?: fg, n >= 3 || StudyGuard.closes())
                    val what = (media?.title ?: title).ifBlank { Apps.byPkg(fg)?.label ?: "video" }.take(60)
                    guardNotify(5030, "Timer ruka: time waste", "\"$what\"  -  " + StudyGuard.line(n))
                    ZiteLog.add("guard", "Blocked: $what", TimerState.subject(), TimerState.topic(), 0.0, "strike $n  app ${media?.pkg ?: fg}")
                    toast("Video roka gaya, padhai par lautao")
                }
                return true
            }
            "unsure" -> {
                pauseForGuard()
                accrueWaste(true)
                if (now - unsureAt >= 90_000L) {
                    unsureAt = now
                    val what = (media?.title ?: "").take(60)
                    guardNotify(5032, "Timer ruka: study video nahi mila", (if (what.isNotBlank()) "\"$what\" study jaisa nahi laga. " else "YouTube feed / unknown video. ") + "Timer sirf study video par chalta hai. Study hai toh timer pill me tick dabao.")
                    ZiteLog.add("guard", "Paused (not study): " + what.ifBlank { "feed" }, TimerState.subject(), "", 0.0, "unsure")
                }
                return true
            }
        }
        return false
    }

    private fun autoPauseIfNeeded() {
        if (!Store.b("timer_auto_pause", true) || !Usage.granted(this)) {
            distractedSince = 0L
            if (Store.b("timer_auto_paused") && !TimerState.running()) {
                TimerState.resume()
                Store.put("timer_auto_paused", false)
            }
            return
        }
        val packageName = Usage.foregroundPackage(this) ?: return
        if (try { guardCheck(packageName) } catch (e: Exception) { Log.e("guard", e); false }) return
        val strictNon = StudyGuard.enabled() && StudyGuard.strict() && packageName != this.packageName && StudyGuard.nonStudyApp(packageName)
        val distracted = packageName != this.packageName && (packageName in Usage.distraction() || strictNon)
        accrueWaste(distracted && StudyGuard.enabled())
        val isStudyApp = !distracted
        if (TimerState.running() && distracted) {
            val graceMs = if (FeatureRegistry.enabled("x12_autopause_grace")) Store.i("autopause_grace_seconds", 10).coerceIn(0, 120) * 1000L else 0L
            if (graceMs == 0L) {
                TimerState.pause()
                Store.put("timer_auto_paused", true)
                distractedSince = 0L
            } else if (distractedSince == 0L) {
                distractedSince = android.os.SystemClock.elapsedRealtime()
            } else if (android.os.SystemClock.elapsedRealtime() - distractedSince >= graceMs) {
                TimerState.pause()
                Store.put("timer_auto_paused", true)
                distractedSince = 0L
            }
        } else if (!TimerState.running() && Store.b("timer_auto_paused") && isStudyApp) {
            TimerState.resume()
            Store.put("timer_auto_paused", false)
            distractedSince = 0L
        } else if (!distracted) {
            distractedSince = 0L
        }
    }

    private fun resumeAfterIdle() {
        if (!FeatureRegistry.enabled("x13_idle_detection") || !Store.b("timer_idle_paused") || !TimerState.active()) return
        val power = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
        if (power.isInteractive && !keyguard.isKeyguardLocked) {
            TimerState.resume()
            Store.put("timer_idle_paused", false)
        }
    }

    private fun phaseDone() {
        buzz()
        if (TimerState.phase() == "work") {
            TimerState.bankWork()
            Store.put("pomo_done", Store.i("pomo_done") + 1)
            Store.put("timer_phase", "break")
        } else {
            Store.put("timer_phase", "work")
        }
        val now = System.currentTimeMillis()
        Store.put("timer_acc", 0L)
        Store.put("timer_seg", now)
        Store.put("timer_heartbeat", now)
        try {
            nm().notify(
                5002,
                Notification.Builder(
                    this,
                    CH_INFO,
                ).setSmallIcon(
                    android.R.drawable.ic_lock_idle_alarm,
                ).setContentTitle(
                    if (TimerState.phase() == "break") "Focus block done" else "Break over",
                ).setContentText(
                    if (TimerState.phase() == "break") "Take ${TimerState.breakMin()} minutes off the screen." else "Back to ${TimerState.subject()}.",
                ).setAutoCancel(true).setContentIntent(
                    PendingIntent.getActivity(this, 5002, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                ).build(),
            )
        } catch (e: Exception) { Log.e("timer", e) }
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 200, 120, 200, 120, 400), -1))
        } catch (e: Exception) { Log.e("timer", e) }
    }

    private fun buildOverlay() {
        if (pill != null) return
        if (!canOverlay()) return
        val c = applicationContext
        val root =
            LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                // iOS-style glass pill: top-lit gradient, hairline edge, soft shadow
                background =
                    android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xF2323029.toInt(), 0xF2181715.toInt())).apply {
                        cornerRadius = T.dpf(18f)
                        setStroke(T.dp(1) / 2 + 1, 0x5CFFFFFF)
                    }
                padDp(9, 6, 9, 6)
                T.elevate(this, 8, 18)
            }
        val top = c.hbox()
        val d = View(c)
        dot = d
        top.addView(d, LinearLayout.LayoutParams(T.dp(8), T.dp(8)))
        val tv = c.text("00:00", 13f, 3, 0xFFFFFFFF.toInt()).tabular()
        timeV = tv
        top.addView(tv, lpm(-2, -2, 8, 0, 0, 0))
        val label =
            c.text(
                TimerState.subject() +
                    TimerState.topic().takeIf {
                        it.isNotBlank()
                    }?.let { " - $it" }.orEmpty(),
                10f,
                1,
                0xFFD6D0C6.toInt(),
                1,
            )
        labelV = label
        labelBase = label.text.toString()
        label.maxWidth = T.dp(130)
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        top.addView(label, lpm(-2, -2, 8, 0, 0, 0))
        root.addView(top)
        val det = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; padDp(0, 6, 0, 0) }
        val info = c.text("", 9.5f, 1, 0xFFD6D0C6.toInt())
        val info2 = c.text("", 9.5f, 2, 0xFF8FD8A8.toInt())
        val goalBar = GoalBar(c, 0f, T.sage, 4)
        det.addView(info)
        det.addView(info2, lp(-2, -2, 1))
        guardV = info2
        det.addView(goalBar, LinearLayout.LayoutParams(-1, T.dp(4)).apply { topMargin = T.dp(4) })
        root.addView(det)
        infoV = info
        barV = goalBar
        detV = det
        val pn =
            LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                visibility = View.GONE
                padDp(0, 8, 0, 0)
            }
        panelV = pn

        fun b(
            ic: String,
            lbl: String,
            tint: Int,
            f: () -> Unit,
        ): View =
            c.hbox().apply {
                background = T.round(T.withAlpha(tint, 0.34f), 15)
                padDp(9, 6, 9, 6)
                contentDescription = lbl
                addView(c.icon(ic, 0xFFF8F5F0.toInt(), 16, 2f))
                setOnClickListener { f() }
            }
        pauseB = null
        val pauseBtn =
            b("pause", "Pause", 0xFFE0A030.toInt()) {
                Store.put("timer_auto_paused", false)
                Store.put("timer_idle_paused", false)
                if (TimerState.running()) TimerState.pause() else TimerState.resume()
                tick()
            }
        pauseB = pauseBtn as? LinearLayout
        pn.addView(pauseBtn, lpm(-2, -2, 0, 0, 6, 0))
        pn.addView(
            b("check", "Count as study", 0xFF5AA9E6.toInt()) {
                val m = StudyGuard.current(Slot.fgPkg)
                if (m != null && m.title.isNotBlank()) {
                    StudyGuard.allow(m.title)
                    Store.put("guard_state", "study")
                    if (!TimerState.running() && Store.b("timer_auto_paused")) {
                        TimerState.resume()
                        Store.put("timer_auto_paused", false)
                    }
                    toast("Yeh video study maana gaya")
                    tick()
                } else {
                    toast("Koi video nahi chal raha")
                }
            },
            lpm(-2, -2, 0, 0, 6, 0),
        )
        pn.addView(
            b("stop", "Save", 0xFF4CAF7A.toInt()) {
                toast(TimerState.finish(true).message)
                shutdown()
            },
            lpm(-2, -2, 0, 0, 6, 0),
        )
        pn.addView(
            b("close", "Discard", 0xFFE05555.toInt()) {
                // Destructive: needs a second tap within 4 seconds so a stray touch cannot lose a session.
                val now = System.currentTimeMillis()
                if (now - discardAsk < 4000L) {
                    TimerState.finish(false)
                    toast("Session discarded")
                    shutdown()
                } else {
                    discardAsk = now
                    toast("Tap Discard again to throw this session away")
                }
            },
        )
        panel = pn
        root.addView(pn)
        val params =
            Overlay.params().apply {
                val dm = resources.displayMetrics
                x = Store.i("timer_x", T.dp(24)).coerceIn(0, (dm.widthPixels - T.dp(90)).coerceAtLeast(0))
                y = Store.i("timer_y", T.dp(120)).coerceIn(0, (dm.heightPixels - T.dp(60)).coerceAtLeast(0))
            }
        // Keep the whole pill on screen after it grows or shrinks, and dock it to the nearest side edge after a drag.
        fun fit(animate: Boolean = false) {
            val dm = c.resources.displayMetrics
            val m = T.dp(6)
            val w = root.width.coerceAtLeast(T.dp(30))
            val hh = root.height.coerceAtLeast(T.dp(30))
            val maxX = (dm.widthPixels - w - m).coerceAtLeast(m)
            val maxY = (dm.heightPixels - hh - m).coerceAtLeast(m)
            val tx = if (params.x + w / 2 < dm.widthPixels / 2) m else maxX
            val ty = params.y.coerceIn(m, maxY)
            if (animate) {
                val fx = params.x
                val fy = params.y
                snapAnim?.cancel()
                snapAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 220
                    interpolator = android.view.animation.DecelerateInterpolator()
                    addUpdateListener {
                        val f = it.animatedValue as Float
                        params.x = (fx + (tx - fx) * f).toInt()
                        params.y = (fy + (ty - fy) * f).toInt()
                        try { Overlay.update(c, "timer", params) } catch (e: Exception) { Log.e("timer-snap", e) }
                    }
                    start()
                }
            } else {
                params.x = params.x.coerceIn(m, maxX)
                params.y = ty
                try { Overlay.update(c, "timer", params) } catch (e: Exception) { Log.e("timer-fit", e) }
            }
            Store.put("timer_x", tx.coerceAtLeast(0))
            Store.put("timer_y", ty)
        }
        val paramsRef: android.view.WindowManager.LayoutParams = params
        // After 5 seconds the timer shrinks to a small time-only chip so it never covers the notes; a tap brings the details back.
        fun setCompact(on: Boolean) {
            if (pill == null) return
            label.visibility = if (on) View.GONE else View.VISIBLE
            // Hidden state: only a small pulsing dot. The time shows after a tap, then it tucks away again.
            tv.visibility = if (on) View.GONE else View.VISIBLE
            det.visibility = if (on) View.GONE else View.VISIBLE
            dot?.layoutParams = (dot?.layoutParams as? LinearLayout.LayoutParams)?.apply { width = T.dp(if (on) 12 else 8); height = T.dp(if (on) 12 else 8) }
            if (on) {
                pn.visibility = View.GONE
                expanded = false
                pulse?.cancel()
                pulse = android.animation.ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.35f).apply {
                    duration = 900
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    start()
                }
            } else {
                pulse?.cancel()
                dot?.alpha = 1f
                pulse = android.animation.ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.55f).apply {
                    duration = 1200
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    start()
                }
                infoAt = 0L
                root.scaleX = 0.8f
                root.scaleY = 0.8f
                root.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(android.view.animation.OvershootInterpolator(1.3f)).start()
            }
            root.padDp(if (on) 9 else 11, if (on) 9 else 7, if (on) 9 else 11, if (on) 9 else 7)
            root.post { root.post { fit() } }
            root.alpha = if (on) 0.9f else 1f
            try { Overlay.update(c, "timer", paramsRef) } catch (e: Exception) { Log.e("timer-compact", e) }
        }
        val compactR = Runnable { setCompact(true) }
        compactRun = compactR
        fun awake(ms: Long = 5000L) {
            h.removeCallbacks(compactR)
            h.postDelayed(compactR, ms)
        }
        lp = params
        pill = root
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        root.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnim?.cancel()
                    awake(if (expanded) 9000L else 5000L)
                    sx = e.rawX
                    sy = e.rawY
                    ox = params.x
                    oy = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (Math.abs(dx) + Math.abs(dy) > T.dp(8)) moved = true
                    if (moved) {
                        val dm = c.resources.displayMetrics
                        params.x = (ox + dx).coerceIn(0, (dm.widthPixels - root.width.coerceAtLeast(T.dp(60))).coerceAtLeast(0))
                        params.y = (oy + dy).coerceIn(0, (dm.heightPixels - root.height.coerceAtLeast(T.dp(40))).coerceAtLeast(0))
                        Overlay.update(c, "timer", params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        fit(true)
                    } else if (label.visibility == View.GONE) {
                        setCompact(false)
                        awake(5000L)
                    } else {
                        expanded = !expanded
                        pn.visibility = if (expanded) View.VISIBLE else View.GONE
                        Overlay.update(c, "timer", params)
                        root.post { root.post { fit() } }
                        awake(if (expanded) 9000L else 5000L)
                    }
                }
            }
            true
        }
        Overlay.show(c, "timer", root, params)
        setCompact(true)
    }

    private fun shutdown() {
        pulse?.cancel()
        pulse = null
        snapAnim?.cancel()
        snapAnim = null
        compactRun?.let { h.removeCallbacks(it) }
        compactRun = null
        panelV = null
        h.removeCallbacks(tickR)
        Overlay.remove(applicationContext, "timer")
        pill = null
        infoV = null
        guardV = null
        pauseB = null
        barV = null
        detV = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        pulse?.cancel()
        pulse = null
        snapAnim?.cancel()
        compactRun?.let { h.removeCallbacks(it) }
        h.removeCallbacks(tickR)
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: IllegalArgumentException) {
            Log.e("timer-screen-receiver", e)
        }
        Overlay.remove(applicationContext, "timer")
        pill = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
    }
}
