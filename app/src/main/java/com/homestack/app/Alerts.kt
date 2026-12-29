package com.homestack.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** A notification the dashboard kept for this phone: what it says and the stack's page it opens. */
data class Alert(val id: Long, val app: String, val title: String, val body: String, val url: String, val tag: String?)

/** What the dashboard answers: the newest it has kept, and those since the last this phone saw, newest first. */
fun parseAlerts(json: String): Pair<Long, List<Alert>> {
    val answer = JSONObject(json)
    val notes = answer.optJSONArray("notes")
    val alerts = (0 until (notes?.length() ?: 0)).map { i ->
        val n = notes!!.getJSONObject(i)
        Alert(n.getLong("id"), n.optString("app"), n.optString("title"), n.optString("body"), n.optString("url", "/"),
            n.optString("tag").takeIf { !n.isNull("tag") && it.isNotEmpty() })
    }
    return answer.optLong("latest") to alerts
}

/**
 * The stack's notifications, collected from the dashboard every quarter of an hour (and whenever one
 * of the apps opens) with the sign-in the pages hold, each shown under the app whose page it opens.
 */
object Alerts {
    private const val PREFS = "alerts"
    private const val KEY_AFTER = "after"
    private const val WORK = "alerts"

    /** Keeps the quarter-hourly check going, and checks now. */
    fun schedule(context: Context) {
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val work = WorkManager.getInstance(context)
        work.enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AlertsWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
        )
        work.enqueueUniqueWork("$WORK-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<AlertsWorker>().setConstraints(online).build())
    }

    /** Asks the dashboard what's new and shows it. False when it couldn't, to be tried again. */
    suspend fun check(context: Context): Boolean = withContext(Dispatchers.IO) {
        val address = Stack.address(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val after = prefs.getLong(KEY_AFTER, -1)
        val query = if (after >= 0) "?after=$after" else ""
        val answer = runCatching {
            (URL("$address/notify/since$query").openConnection() as HttpURLConnection).run {
                connectTimeout = 10_000
                readTimeout = 20_000
                CookieManager.getInstance().getCookie(address)?.let { setRequestProperty("Cookie", it) }
                try {
                    if (responseCode == 200) inputStream.bufferedReader().readText() else null
                } finally {
                    disconnect()
                }
            }
        }.getOrNull() ?: return@withContext false
        val (latest, alerts) = runCatching { parseAlerts(answer) }.getOrNull() ?: return@withContext false
        alerts.asReversed().forEach { show(context, it) }
        prefs.edit().putLong(KEY_AFTER, latest).apply()
        true
    }

    private fun show(context: Context, alert: Alert) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService<NotificationManager>() ?: return
        val app = opened(context, Stack.owner(alert.url.substringBefore('#').substringBefore('?')))
        val channel = "notices-${app.name.lowercase()}"
        manager.notificationChannels.filter { it.id.startsWith("alerts-") }.forEach { manager.deleteNotificationChannel(it.id) }
        manager.createNotificationChannel(
            NotificationChannel(channel, app.label, NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) },
        )
        val page = Intent().setComponent(app.component(context))
            .putExtra(EXTRA_PATH, alert.url)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val tap = PendingIntent.getActivity(context, alert.id.toInt(), page, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(glyph(app))
            .setColor(app.accent)
            .setContentTitle(alert.title)
            .setContentText(alert.body)
            .setStyle(Notification.BigTextStyle().bigText(alert.body))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        manager.notify(alert.tag ?: "alert-${alert.id}", 0, notification)
    }

    /** The app that opens it: its owner, or the dashboard if that icon is turned off. */
    private fun opened(context: Context, owner: StackApp): StackApp {
        val state = context.packageManager.getComponentEnabledSetting(owner.component(context))
        return if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) StackApp.Dashboard else owner
    }

    private fun glyph(app: StackApp): Int = when (app) {
        StackApp.Dashboard -> R.drawable.ic_stack_glyph
        StackApp.Calendar -> R.drawable.ic_calendar_glyph
        StackApp.Library -> R.drawable.ic_library_glyph
        StackApp.Situation -> R.drawable.ic_situation_glyph
        StackApp.Tapes -> R.drawable.ic_tapes_glyph
    }
}

class AlertsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (Alerts.check(applicationContext)) Result.success() else Result.retry()
}
