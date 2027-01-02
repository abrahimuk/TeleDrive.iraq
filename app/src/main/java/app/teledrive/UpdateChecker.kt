package app.teledrive

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val API_URL = "https://api.github.com/repos/abrahimuk/TeleDrive.iraq/releases/latest"
    // عند تفعيلها، أي إصدار أقدم من أحدث إصدار على GitHub Releases يظهر له تحديث إجباري
    private const val FORCE_UPDATE_FOR_OLDER = true
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var checkedThisSession = false

    fun check(act: Activity, manual: Boolean = false) {
        if (!manual && checkedThisSession) return
        checkedThisSession = true

        Thread {
            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 15000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TeleDrive-Android")
                }
                if (conn.responseCode !in 200..299) {
                    if (manual) main.post { showManualMsg(act, "تعذّر فحص التحديثات حالياً (${conn.responseCode})") }
                    return@Thread
                }
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(raw)
                val tag = json.optString("tag_name", "").trim()
                val latest = tag.removePrefix("v").removePrefix("V").trim()
                val current = runCatching {
                    act.packageManager.getPackageInfo(act.packageName, 0).versionName.orEmpty()
                }.getOrDefault("0.0.0").removePrefix("v").removePrefix("V").trim()

                if (latest.isEmpty() || !isNewer(latest, current)) {
                    if (manual) main.post { showManualMsg(act, "أنت تستخدم أحدث إصدار ($current) ✅") }
                    return@Thread
                }

                val body = json.optString("body", "").trim()
                val title = json.optString("name", "").trim()
                val htmlUrl = json.optString("html_url", "https://github.com/abrahimuk/TeleDrive.iraq/releases/latest")
                var downloadUrl = htmlUrl
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "").lowercase()
                        if (name.endsWith(".apk")) {
                            downloadUrl = a.optString("browser_download_url", htmlUrl)
                            break
                        }
                    }
                }

                val hasForceTag = body.contains("[MANDATORY]", true) ||
                    body.contains("[إجباري]") ||
                    body.contains("[اجباري]") ||
                    title.contains("[MANDATORY]", true) ||
                    title.contains("[إجباري]")
                val mandatory = FORCE_UPDATE_FOR_OLDER || hasForceTag

                main.post {
                    if (act.isFinishing || act.isDestroyed) return@post
                    val msg = buildString {
                        append("يتوفر إصدار جديد من Tele Drive: $latest\n")
                        append("إصدارك الحالي: $current\n")
                        if (mandatory) append("\n⚠️ هذا التحديث إجباري للاستمرار في استخدام التطبيق.\n")
                        if (body.isNotEmpty()) append("\nالجديد في التحديث:\n$body")
                    }
                    val builder = AlertDialog.Builder(act)
                        .setTitle(if (mandatory) "تحديث إجباري $latest" else "تحديث جديد $latest")
                        .setMessage(msg)
                        .setCancelable(!mandatory)
                        .setPositiveButton("تحميل التحديث") { _, _ ->
                            runCatching {
                                act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)))
                            }
                            if (mandatory) {
                                // أبقِ التطبيق مقفلاً حتى يثبّت المستخدم التحديث
                                main.postDelayed({ if (!act.isFinishing) act.finishAffinity() }, 600)
                            }
                        }
                    if (!mandatory) {
                        builder.setNegativeButton("لاحقاً", null)
                    } else {
                        builder.setNegativeButton("إغلاق التطبيق") { _, _ -> act.finishAffinity() }
                    }
                    builder.show()
                }
            } catch (e: Exception) {
                if (manual) main.post { showManualMsg(act, "تعذّر الاتصال بـ GitHub: ${e.message}") }
            }
        }.start()
    }

    private fun isNewer(latest: String, current: String): Boolean {
        val lParts = latest.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val cParts = current.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val max = maxOf(lParts.size, cParts.size)
        for (i in 0 until max) {
            val l = lParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun showManualMsg(act: Activity, msg: String) {
        if (act.isFinishing || act.isDestroyed) return
        AlertDialog.Builder(act)
            .setTitle("فحص التحديثات")
            .setMessage(msg)
            .setPositiveButton("حسناً", null)
            .show()
    }
}
