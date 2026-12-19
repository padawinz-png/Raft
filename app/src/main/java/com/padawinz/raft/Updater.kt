package com.padawinz.raft

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Checks GitHub Releases for a newer build (tags are "build-<versionCode>", made by CI),
 * downloads its APK and hands it to the system installer.
 */
class Updater(private val activity: Activity) {
    @Volatile var status = ""
        private set
    @Volatile var busy = false
        private set

    private val main = Handler(Looper.getMainLooper())

    val versionCode: Long = run {
        val pi = activity.packageManager.getPackageInfo(activity.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }
    val versionName: String = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "?"

    fun check() {
        if (busy) return
        busy = true
        status = "Checking for updates…"
        thread {
            try {
                val json = JSONObject(get(LATEST_URL).readBytes().decodeToString())
                val tag = json.getString("tag_name")
                val latest = tag.removePrefix("build-").toLongOrNull() ?: 0L
                if (latest <= versionCode) {
                    status = "Up to date (build $versionCode)"
                    return@thread
                }
                val assets = json.getJSONArray("assets")
                var url: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
                }
                if (url == null) { status = "Build $latest has no APK yet"; return@thread }
                status = "Downloading build $latest…"
                val file = File(activity.cacheDir, "update.apk")
                get(url).use { input -> file.outputStream().use { input.copyTo(it) } }
                main.post { install(file, latest) }
            } catch (e: Exception) {
                status = "Update check failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    private fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 10000; readTimeout = 30000
        setRequestProperty("Accept", "application/vnd.github+json")
        instanceFollowRedirects = true
        if (responseCode !in 200..299) throw Exception("HTTP $responseCode")
        inputStream
    }

    private fun install(apk: File, build: Long) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            status = "Allow installs from this app, then tap Check again"
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
            return
        }
        try {
            val installer = activity.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("update.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(activity, id, Intent(activity, InstallReceiver::class.java), flags)
                session.commit(pi.intentSender)
            }
            status = "Installing build $build…"
        } catch (e: Exception) {
            status = "Install failed: ${e.message}"
        }
    }

    companion object {
        const val LATEST_URL = "https://api.github.com/repos/padawinz-png/Raft/releases/latest"
    }
}

/** Receives installer status; shows the system confirm dialog when it asks for one. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(confirm)
            }
        }
    }
}
