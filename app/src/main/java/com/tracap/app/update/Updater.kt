package com.tracap.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.tracap.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class Release(val version: String, val notes: String, val apkUrl: String, val apkSize: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Looks for a newer version on GitHub Releases, downloads it and hands it to the system installer,
 * which only accepts it if it is signed with the same key as this app.
 */
@Singleton
class Updater @Inject constructor(@ApplicationContext private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private var checkedThisLaunch = false

    /** Replaced only by tests, in debug builds. */
    var releaseUrl = "https://api.github.com/repos/ImadKhan1999/Tracap/releases/latest"

    /** Quiet check, once per launch: only speaks up when there is an update. */
    fun checkOnLaunch() {
        if (checkedThisLaunch) return
        checkedThisLaunch = true
        check(manual = false)
    }

    fun check(manual: Boolean) {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        scope.launch {
            _state.value = try {
                val release = withContext(Dispatchers.IO) { fetchLatest() }
                when {
                    release != null && isNewer(release.version, BuildConfig.VERSION_NAME) -> UpdateState.Available(release)
                    manual -> UpdateState.UpToDate
                    else -> UpdateState.Idle
                }
            } catch (e: Exception) {
                if (manual) UpdateState.Failed("Could not check for updates: ${e.message}") else UpdateState.Idle
            }
        }
    }

    fun dismiss() { _state.value = UpdateState.Idle }

    fun download(release: Release) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(release, 0f)
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { fetchApk(release) }
                _state.value = UpdateState.Ready(release, file)
                install(file)
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("Download failed: ${e.message}")
            }
        }
    }

    /** Opens the installer, or first the setting that lets Tracap install its own updates. */
    fun install(file: File) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        } else {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { _state.value = UpdateState.Failed("Could not open the installer: ${it.message}") }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "Tracap/${BuildConfig.VERSION_NAME}")
    }

    private fun fetchLatest(): Release? {
        val connection = open(releaseUrl)
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode == 404) return null
            if (connection.responseCode != 200) throw IOException("GitHub answered ${connection.responseCode}")
            return parseRelease(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchApk(release: Release): File {
        val folder = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, "tracap-update.apk")
        val connection = open(release.apkUrl)
        try {
            if (connection.responseCode != 200) throw IOException("server answered ${connection.responseCode}")
            var done = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (release.apkSize > 0) {
                            _state.value = UpdateState.Downloading(release, (done.toFloat() / release.apkSize).coerceAtMost(1f))
                        }
                    }
                }
            }
            if (release.apkSize > 0 && done != release.apkSize) throw IOException("the file is incomplete")
            return file
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        fun parseRelease(json: String): Release? {
            val root = JSONObject(json)
            val assets = root.optJSONArray("assets") ?: return null
            val apk = (0 until assets.length()).map(assets::getJSONObject)
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            return Release(
                version = root.getString("tag_name").removePrefix("v"),
                notes = plainText(root.optString("body")),
                apkUrl = apk.getString("browser_download_url"),
                apkSize = apk.optLong("size"),
            )
        }

        /** Release notes are Markdown; the popup shows plain text. */
        private fun plainText(markdown: String) = markdown.replace("**", "").replace("`", "")
            .replace(Regex("(?m)^#+ "), "").replace(Regex("(?m)^[-*] "), "• ").replace("*", "").trim()

        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
                if (difference != 0) return difference > 0
            }
            return false
        }
    }
}
