package app.teledrive

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val API_URL = "https://api.github.com/repos/abrahimuk/TeleDrive.iraq/releases/latest"

    fun check(activity: Activity) {
        Thread {
            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TeleDrive-Android")
                }
                if (conn.responseCode != 200) return@Thread
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val latestTag = json.optString("tag_name", "").trim()
                val notes = json.optString("body", "").trim()
                var downloadUrl = json.optString("html_url", "https://github.com/abrahimuk/TeleDrive.iraq/releases")

                // البحث عن رابط تحميل ملف APK مباشرةً إن وجد
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            downloadUrl = a.optString("browser_download_url", downloadUrl)
                            break
                        }
                    }
                }

                val currentVer = activity.packageManager
                    .getPackageInfo(activity.packageName, 0).versionName ?: "0.0.0"

                if (isNewer(latestTag, currentVer)) {
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        val msg = buildString {
                            append("الإصدار الحالي: $currentVer\n")
                            append("الإصدار الجديد: $latestTag\n")
                            if (notes.isNotEmpty()) {
                                append("\nالجديد في هذا التحديث:\n")
                                append(notes.take(400))
                            }
                        }
                        AlertDialog.Builder(activity)
                            .setTitle("تحديث جديد متوفر")
                            .setMessage(msg)
                            .setPositiveButton("تحديث الآن") { _, _ ->
                                runCatching {
                                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)))
                                }
                            }
                            .setNegativeButton("لاحقاً", null)
                            .show()
                    }
                }
            } catch (_: Exception) {
                // تجاهل أخطاء الشبكة بصمت حتى لا يزعج المستخدم
            }
        }.start()
    }

    private fun parseVersion(raw: String): List<Int> {
        val clean = raw.removePrefix("v").removePrefix("V").substringBefore("-")
        return clean.split(".").mapNotNull { it.toIntOrNull() }
    }

    private fun isNewer(remote: String, local: String): Boolean {
        val r = parseVersion(remote)
        val l = parseVersion(local)
        val max = maxOf(r.size, l.size)
        for (i in 0 until max) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }
}
