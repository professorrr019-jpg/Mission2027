package com.mission.launcher

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Stops background processes of apps not used for a while. Android allows this only for background (cached) processes,
 * and some apps restart themselves; it never touches the foreground app, media apps, or the keep list.
 */
object Cleaner {
    private val ALWAYS =
        setOf(
            "com.flexcil.flexcilnote", "org.telegram.messenger", "com.whatsapp", "com.google.android.apps.bard", "com.android.deskclock",
            "com.google.android.deskclock", "com.android.systemui", "com.android.phone", "com.android.mms", "com.google.android.apps.messaging",
        )

    private fun protectedPkgs(c: Context): Set<String> {
        val out = HashSet<String>(ALWAYS)
        out.add(c.packageName)
        try {
            Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')?.let { out.add(it) }
        } catch (e: Exception) { Log.e("cleaner", e) }
        for (i in listOf(Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_VIEW, android.net.Uri.parse("sms:")), Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))) {
            try {
                c.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName?.let { out.add(it) }
            } catch (e: Exception) { Log.e("cleaner", e) }
        }
        out.addAll(Store.stringList("clean_keep"))
        // every app that has a window on screen right now (split screen, floating windows, picture-in-picture)
        try { out.addAll(CircleService.visiblePackages()) } catch (e: Exception) { Log.e("cleaner-visible", e) }
        Slot.fgPkg.takeIf { it.isNotBlank() }?.let { out.add(it) }
        // note-taking, PDF and study tools
        val pm = c.packageManager
        try {
            val study = listOf("note", "pdf", "reader", "flexcil", "goodnotes", "onenote", "notion", "xodo", "kindle", "telegram", "docs", "drive")
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).forEach {
                val k = (it.activityInfo.packageName + " " + it.loadLabel(pm)).lowercase()
                if (study.any { w -> k.contains(w) }) out.add(it.activityInfo.packageName)
            }
        } catch (e: Exception) { Log.e("cleaner-study", e) }
        return out
    }

    private fun isSystemApp(pm: android.content.pm.PackageManager, pkg: String): Boolean {
        val p = pkg.lowercase()
        if (p.startsWith("com.miui.") || p.startsWith("com.xiaomi.") || p.startsWith("com.mi.") || p.startsWith("com.android.") ||
            p.startsWith("android") || p.startsWith("com.google.android.") || p.startsWith("com.qualcomm") || p.startsWith("com.mediatek")
        ) return true
        return try {
            val f = pm.getApplicationInfo(pkg, 0).flags
            (f and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        } catch (e: Exception) {
            true
        }
    }

    /** Returns how many apps were asked to stop. */
    fun run(c: Context, idleOverride: Int? = null): Int {
        if (Store.b("hands_off", false)) return 0
        // never stop anything while more than one app window is on screen (floating windows, split screen)
        if (idleOverride == null) {
            try {
                val w = CircleService.inst?.windows?.count { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION } ?: 0
                if (w > 1) { ActLog.add("cleaner skipped: multi-window"); return 0 }
            } catch (e: Exception) { Log.e("cleaner-mw", e) }
        }
        if (idleOverride == null && !Usage.granted(c)) return 0
        var n = 0
        try {
            val now = System.currentTimeMillis()
            val idle = (idleOverride ?: Store.i("clean_idle", 30).coerceIn(10, 240)) * 60000L
            // never auto-clean in the middle of a study session; a manual "clean now" (idleOverride) still works
            if (idleOverride == null && TimerState.active()) return 0
            val last = HashMap<String, Long>()
            if (idleOverride == null) {
                val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24 * 3600000L, now)?.forEach {
                    val seen = maxOf(it.lastTimeUsed, if (android.os.Build.VERSION.SDK_INT >= 29) it.lastTimeVisible else 0L)
                    if (seen > (last[it.packageName] ?: 0L)) last[it.packageName] = seen
                }
            }
            val keep = protectedPkgs(c)
            val fg = if (Usage.granted(c)) Usage.foregroundPackage(c) else null
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val pm = c.packageManager
            val pkgs = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.distinct()
            val media = listOf("music", "spotify", "youtube", "podcast", "player", "radio", "jio", "gaana", "wynk", "audio")
            for (pkg in pkgs) {
                if (pkg in keep || pkg == fg || media.any { pkg.lowercase().contains(it) }) continue
                // Phone-maker and Google system apps (Security Center, Gallery, Files, Search...) are never stopped:
                // killing them makes HyperOS restart them again and again, which hangs the phone and disturbs floating windows.
                if (isSystemApp(pm, pkg)) continue
                if (now - (last[pkg] ?: 0L) < idle) continue
                try {
                    am.killBackgroundProcesses(pkg)
                    ActLog.add("cleaner stopped " + pkg)
                    n++
                } catch (x: Exception) {
                    Log.e("cleaner", x)
                }
            }
        } catch (e: Exception) {
            Log.e("cleaner", e)
        }
        try { trimOwn(c) } catch (e: Exception) { Log.e("cleaner-own", e) }
        Store.put("clean_last", System.currentTimeMillis())
        Store.put("clean_count", n)
        return n
    }

    /** Deletes this app's own cache files (older than 2 minutes) and trims old log-type data. Never touches notes, plans or settings. */
    fun trimOwn(c: Context): Long {
        var freed = 0L
        val limit = System.currentTimeMillis() - 120000L
        fun wipe(f: java.io.File?, root: Boolean) {
            if (f == null || !f.exists()) return
            if (f.isDirectory) {
                f.listFiles()?.forEach { wipe(it, false) }
                if (!root) f.delete()
            } else if (f.lastModified() < limit) {
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        wipe(c.cacheDir, true)
        wipe(c.codeCacheDir, true)
        try { c.externalCacheDirs?.forEach { wipe(it, true) } } catch (e: Exception) { Log.e("cleaner-ext", e) }
        try { wipe(java.io.File(c.dataDir, "app_webview/Default/Cache"), true) } catch (e: Exception) { Log.e("cleaner-web", e) }
        Store.put("clean_freed_kb", freed / 1024)
        ActLog.add("own cache cleared " + freed / 1024 + " KB")
        return freed
    }

    /** Auto clean interval; default one hour. */
    fun gapMs() = Store.i("clean_every_min", 60).coerceIn(15, 360) * 60000L

    fun schedule(c: Context) {
        if (!Store.b("clean_auto", true)) {
            Sched.cancelClean(c)
            return
        }
        val gap = gapMs()
        val next = Store.l("clean_next", 0L)
        val now = System.currentTimeMillis()
        val at = if (next > now) next else now + gap
        Store.put("clean_next", at)
        Sched.clean(c, at)
    }

    fun fire(c: Context) {
        try {
            if (Store.b("clean_auto", true)) {
                val n = run(c)
                if (Store.b("clean_toast", false)) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post { android.widget.Toast.makeText(c, "Cleared $n idle apps", android.widget.Toast.LENGTH_SHORT).show() }
                }
            }
        } finally {
            Store.put("clean_next", System.currentTimeMillis() + gapMs())
            schedule(c)
        }
    }
}

class CleanReceiver : BroadcastReceiver() {
    override fun onReceive(
        c: Context,
        i: Intent,
    ) {
        val pr = goAsync()
        Thread {
            try {
                Cleaner.fire(c)
            } catch (e: Exception) {
                Log.e("clean-receiver", e)
            } finally {
                pr.finish()
            }
        }.start()
    }
}
