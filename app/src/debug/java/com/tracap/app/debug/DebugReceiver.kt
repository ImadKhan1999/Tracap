package com.tracap.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Debug-only test hooks the CI emulator test drives with `am broadcast`. This class lives in the
 * debug source set only, so it is never part of a release build.
 *
 * HTTPS_CHECK opens an HttpsURLConnection to the given URL using the platform default trust
 * (the system CA store), and logs the outcome. The CI test uses it to prove that installing the
 * Tracap CA into the system store makes an ordinary app — one that trusts only the system store,
 * not user-installed certificates — accept a Tracap-signed certificate.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_HTTPS_CHECK) return
        val url = intent.getStringExtra("url") ?: return
        val pending = goAsync()
        Thread {
            try {
                val connection = URL(url).openConnection() as HttpsURLConnection
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                Log.i(TAG, "$MARKER result=${connection.responseCode}")
                connection.disconnect()
            } catch (e: Exception) {
                Log.i(TAG, "$MARKER error=${e.javaClass.simpleName}:${e.message}")
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "TracapDebug"
        private const val MARKER = "TRACAP_SYSTRUST"
        private const val ACTION_HTTPS_CHECK = "com.tracap.app.debug.HTTPS_CHECK"
    }
}
