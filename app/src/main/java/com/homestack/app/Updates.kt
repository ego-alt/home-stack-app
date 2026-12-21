package com.homestack.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** This app's name on the dashboard: its repo's name, under Services → Phone apps. */
private const val APP = "home-stack-app"

/** A newer build than the one installed. */
data class Release(val versionCode: Int, val versionName: String, val notes: String)

/**
 * Updates from the dashboard, which keeps each release's APK (built and signed by this repo's CI).
 * The dashboard knows you from the sign-in the app's pages already hold, so no token is needed.
 * Asking also tells it which version is installed, for its Services page.
 */
object Updates {

    suspend fun check(context: Context, address: String): UpdateState = withContext(Dispatchers.IO) {
        val (code, name) = installedVersion(context)
        val query = "installed=$code&installed_name=" + URLEncoder.encode(name, "UTF-8")
        val connection = open("$address/phone-apps/$APP/latest?$query", address)
            ?: return@withContext UpdateState.Unreachable
        runCatching {
            connection.use {
                when (it.responseCode) {
                    200 -> {
                        val json = JSONObject(it.inputStream.bufferedReader().readText())
                        if (!json.optBoolean("update") || !json.optBoolean("ready")) UpdateState.UpToDate
                        else json.getJSONObject("latest").let { latest ->
                            UpdateState.Available(Release(latest.getInt("version_code"), latest.getString("version_name"), latest.optString("notes")))
                        }
                    }
                    401, 403 -> UpdateState.SignedOut
                    else -> UpdateState.Unreachable
                }
            }
        }.getOrDefault(UpdateState.Unreachable)
    }

    /** The latest APK, downloaded into the cache, or null if it didn't arrive whole. */
    suspend fun download(context: Context, address: String): File? = withContext(Dispatchers.IO) {
        val target = File(File(context.cacheDir, "updates").apply { mkdirs() }, "$APP.apk")
        val connection = open("$address/phone-apps/$APP/download", address) ?: return@withContext null
        runCatching {
            connection.use {
                if (it.responseCode != 200) return@use null
                target.outputStream().use { out -> it.inputStream.copyTo(out) }
                target
            }
        }.getOrNull()
    }

    private fun open(url: String, address: String): HttpURLConnection? = runCatching {
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 120_000
            CookieManager.getInstance().getCookie(address)?.let { setRequestProperty("Cookie", it) }
        }
    }.getOrNull()

    private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T =
        try { block(this) } finally { disconnect() }
}

/** This build's versionCode and versionName. */
fun installedVersion(context: Context): Pair<Long, String> {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    return code to (info.versionName ?: "")
}

/**
 * Hand the APK to Android's installer, which asks before replacing the app (and refuses a build not
 * signed with the same key). The first time, Android sends you to allow installs from this app.
 */
fun install(context: Context, apk: File) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
    context.startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}
