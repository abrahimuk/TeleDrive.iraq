package app.teledrive

import android.content.Context
import android.text.format.Formatter
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiAi {
    private const val PREF = "td_gemini"
    private const val KEY_API = "api_key"
    private const val KEY_MODEL = "model"
    const val DEFAULT_MODEL = "gemini-2.5-flash"
    private const val MAX_FILE_API_BYTES = 1024L * 1024L * 1024L // 1 GB عملياً على الهاتف (Gemini Files API يدعم حتى 2 GB)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun getApiKey(ctx: Context): String = prefs(ctx).getString(KEY_API, "").orEmpty().trim()
    fun setApiKey(ctx: Context, key: String) = prefs(ctx).edit().putString(KEY_API, key.trim()).commit()
    fun getModel(ctx: Context): String = prefs(ctx).getString(KEY_MODEL, DEFAULT_MODEL).orEmpty().trim().ifEmpty { DEFAULT_MODEL }
    fun setModel(ctx: Context, model: String) = prefs(ctx).edit().putString(KEY_MODEL, model.trim().ifEmpty { DEFAULT_MODEL }).commit()
    fun hasKey(ctx: Context): Boolean = getApiKey(ctx).isNotEmpty()

    private fun callApi(ctx: Context, parts: JSONArray): String {
        val apiKey = getApiKey(ctx)
        if (apiKey.isEmpty()) throw IllegalStateException("الرجاء إدخال مفتاح Gemini API الخاص بك أولاً.")
        val model = getModel(ctx)
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val body = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("parts", parts))
        )

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 25000
            readTimeout = 180000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val raw = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        if (code !in 200..299) {
            val msg = runCatching {
                JSONObject(raw).getJSONObject("error").optString("message", raw)
            }.getOrDefault(raw)
            throw RuntimeException("خطأ Gemini ($code): $msg")
        }
        val json = JSONObject(raw)
        val candidates = json.optJSONArray("candidates") ?: return "لم يصل رد من Gemini."
        if (candidates.length() == 0) return "لم يصل رد من Gemini."
        val outParts = candidates.getJSONObject(0)
            .optJSONObject("content")
            ?.optJSONArray("parts") ?: return "لم يصل نص في الرد."
        val sb = StringBuilder()
        for (i in 0 until outParts.length()) {
            val t = outParts.getJSONObject(i).optString("text", "")
            if (t.isNotEmpty()) sb.append(t)
        }
        return sb.toString().trim().ifEmpty { "رد فارغ من Gemini." }
    }

    fun askText(ctx: Context, prompt: String): String {
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        return callApi(ctx, parts)
    }

    /** ينزّل الملف (أو يدمج أجزاءه في ملف مؤقت) دون تحميله كاملاً في الرام. */
    private fun materializeItem(ctx: Context, item: Item): Pair<File, Boolean> {
        if (item.parts.isEmpty()) throw IllegalStateException("الملف فارغ")
        if (item.parts.size == 1) {
            val doc = item.parts[0]
            val done = Tg.call(TdApi.DownloadFile(doc.document.id, 1, 0, 0, true)) as TdApi.File
            val f = File(done.local.path)
            if (!f.exists()) throw IllegalStateException("تعذّر تنزيل الملف من تيليغرام")
            return f to false
        }
        val safeName = item.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val merged = File(ctx.cacheDir, "gemini_merge_${System.currentTimeMillis()}_$safeName")
        BufferedOutputStream(FileOutputStream(merged)).use { out ->
            val buf = ByteArray(128 * 1024)
            for (part in item.parts) {
                val done = Tg.call(TdApi.DownloadFile(part.document.id, 1, 0, 0, true)) as TdApi.File
                val pf = File(done.local.path)
                if (!pf.exists()) throw IllegalStateException("تعذّر تنزيل أحد أجزاء الملف")
                BufferedInputStream(FileInputStream(pf)).use { inp ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
        }
        return merged to true
    }

    private data class UploadedFile(val name: String, val uri: String, val mime: String, val state: String)

    /** رفع الملف مباشرة عبر Gemini Files API (Resumable Streaming) لدعم الملفات الكبيرة حتى أكثر من 1 GB. */
    private fun uploadToGeminiFilesApi(apiKey: String, file: File, mimeType: String, displayName: String): UploadedFile {
        val totalBytes = file.length()
        val initUrl = "https://generativelanguage.googleapis.com/upload/v1beta/files?key=$apiKey"
        val initConn = (URL(initUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 25000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            setRequestProperty("X-Goog-Upload-Command", "start")
            setRequestProperty("X-Goog-Upload-Header-Content-Length", totalBytes.toString())
            setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        val meta = JSONObject().put("file", JSONObject().put("display_name", displayName))
        OutputStreamWriter(initConn.outputStream, Charsets.UTF_8).use { it.write(meta.toString()) }
        val initCode = initConn.responseCode
        if (initCode !in 200..299) {
            val err = initConn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw RuntimeException("فشل بدء رفع الملف لـ Gemini ($initCode): $err")
        }
        val uploadUrl = initConn.getHeaderField("X-Goog-Upload-URL")
            ?: initConn.getHeaderField("x-goog-upload-url")
            ?: throw RuntimeException("لم يرجع Gemini رابط الرفع (Upload URL)")

        val upConn = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 30000
            readTimeout = 300000
            doOutput = true
            setFixedLengthStreamingMode(totalBytes)
            setRequestProperty("Content-Length", totalBytes.toString())
            setRequestProperty("X-Goog-Upload-Offset", "0")
            setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
        }
        BufferedInputStream(FileInputStream(file)).use { inp ->
            BufferedOutputStream(upConn.outputStream).use { out ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                out.flush()
            }
        }
        val upCode = upConn.responseCode
        val upStream = if (upCode in 200..299) upConn.inputStream else upConn.errorStream
        val upRaw = BufferedReader(InputStreamReader(upStream, Charsets.UTF_8)).use { it.readText() }
        if (upCode !in 200..299) {
            throw RuntimeException("فشل رفع الملف الكبير لـ Gemini ($upCode): $upRaw")
        }
        val fObj = JSONObject(upRaw).getJSONObject("file")
        return UploadedFile(
            name = fObj.getString("name"),
            uri = fObj.getString("uri"),
            mime = fObj.optString("mimeType", mimeType),
            state = fObj.optString("state", "ACTIVE")
        )
    }

    private fun waitUntilActive(apiKey: String, uploaded: UploadedFile): UploadedFile {
        var cur = uploaded
        var tries = 0
        while (cur.state == "PROCESSING" && tries < 30) {
            Thread.sleep(3000)
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/${cur.name}?key=$apiKey").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 30000
            }
            if (conn.responseCode in 200..299) {
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val fObj = JSONObject(raw)
                cur = cur.copy(state = fObj.optString("state", "ACTIVE"), uri = fObj.optString("uri", cur.uri))
            }
            tries++
        }
        if (cur.state == "FAILED") throw RuntimeException("فشل Gemini في معالجة هذا الملف.")
        return cur
    }

    private fun deleteUploadedFile(apiKey: String, name: String) {
        runCatching {
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/$name?key=$apiKey").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 10000
                readTimeout = 10000
            }
            conn.responseCode
        }
    }

    private fun effectiveMimeForGemini(item: Item): String {
        val ext = item.ext.lowercase()
        val m = item.mime.lowercase()
        return when {
            ext == "pdf" || m == "application/pdf" -> "application/pdf"
            ext in setOf("txt", "log", "md", "markdown", "ini", "cfg", "conf", "kt", "kts", "java", "py", "js", "ts", "c", "cpp", "h", "cs", "php", "sql", "yaml", "yml", "sh", "gradle") -> "text/plain"
            ext == "csv" -> "text/csv"
            ext == "json" -> "application/json"
            ext == "xml" -> "application/xml"
            ext in setOf("html", "htm") -> "text/html"
            m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/") || m.startsWith("text/") -> item.mime
            ext in setOf("jpg", "jpeg") -> "image/jpeg"
            ext == "png" -> "image/png"
            ext == "webp" -> "image/webp"
            ext == "mp4" -> "video/mp4"
            ext == "mkv" -> "video/x-matroska"
            ext == "mp3" -> "audio/mp3"
            ext == "m4a" -> "audio/mp4"
            ext == "wav" -> "audio/wav"
            ext == "ogg" || ext == "opus" -> "audio/ogg"
            else -> ""
        }
    }

    fun askAboutFile(ctx: Context, item: Item, question: String): String {
        val apiKey = getApiKey(ctx)
        if (apiKey.isEmpty()) throw IllegalStateException("الرجاء إدخال مفتاح Gemini API الخاص بك أولاً.")

        val mime = effectiveMimeForGemini(item)
        if (mime.isEmpty() || item.size > MAX_FILE_API_BYTES) {
            return askText(
                ctx,
                "أنت مساعد ذكي داخل تطبيق Tele Drive. أجب باللغة العربية.\n" +
                    "اسم الملف: ${item.name}\n" +
                    "النوع: ${item.category} (${item.mime})\n" +
                    "الحجم: ${Formatter.formatFileSize(ctx, item.size)}\n" +
                    "ملاحظة: هذه الصيغة ثنائية غير مدعومة للقراءة المباشرة أو أكبر من الحد العملي (1 GB).\n" +
                    "طلب المستخدم: $question"
            )
        }

        val (localFile, shouldDeleteLocal) = materializeItem(ctx, item)
        var uploaded: UploadedFile? = null
        return try {
            // للملفات النصية الصغيرة جداً نرسلها نصياً مباشرة لأسرع استجابة، وما فوق ذلك (PDF، صور، فيديو، صوت، نصوص كبيرة) يُرفع بـ Gemini Files API!
            if (mime == "text/plain" && localFile.length() <= 60_000L) {
                val content = localFile.readText(Charsets.UTF_8)
                askText(
                    ctx,
                    "أنت مساعد ذكي داخل تطبيق Tele Drive. أجب باللغة العربية بوضوح واختصار.\n" +
                        "اسم الملف: ${item.name}\n" +
                        "محتوى الملف:\n$content\n\n" +
                        "طلب المستخدم: $question"
                )
            } else {
                uploaded = waitUntilActive(apiKey, uploadToGeminiFilesApi(apiKey, localFile, mime, item.name))
                val parts = JSONArray()
                    .put(
                        JSONObject().put(
                            "file_data",
                            JSONObject()
                                .put("mime_type", uploaded.mime)
                                .put("file_uri", uploaded.uri)
                        )
                    )
                    .put(
                        JSONObject().put(
                            "text",
                            "أنت مساعد ذكي داخل تطبيق Tele Drive. أجب باللغة العربية بوضوح واختصار.\n" +
                                "اسم الملف: ${item.name}\n" +
                                "طلب المستخدم: $question"
                        )
                    )
                callApi(ctx, parts)
            }
        } finally {
            uploaded?.let { deleteUploadedFile(apiKey, it.name) }
            if (shouldDeleteLocal) runCatching { localFile.delete() }
        }
    }

    fun askAboutLibrary(ctx: Context, items: List<Item>, question: String): String {
        val sb = StringBuilder()
        sb.append("أنت مساعد ذكي داخل تطبيق Tele Drive (تخزين سحابي على تيليغرام). أجب باللغة العربية بوضوح واختصار.\n")
        sb.append("إجمالي الملفات: ${items.size}\n")
        sb.append("قائمة الملفات (الاسم | التصنيف | الحجم | المجلد):\n")
        for (it in items.take(200)) {
            val folderPath = FolderStore.pathString(ctx, FolderStore.folderOf(ctx, it.id))
            sb.append("- ${it.name} | ${it.category} | ${Formatter.formatFileSize(ctx, it.size)} | $folderPath\n")
        }
        sb.append("\nسؤال المستخدم: $question")
        return askText(ctx, sb.toString())
    }

    /** يطلب من Gemini اقتراح مجلدات (وحتى مجلدات فرعية مثل دراسة/كيمياء) لكل ملف. */
    fun classifyFiles(ctx: Context, items: List<Item>): List<Pair<String, String>> {
        if (items.isEmpty()) return emptyList()
        val sb = StringBuilder()
        sb.append("صنّف هذه الملفات داخل مجلدات عربية واضحة ومرتّبة. يمكنك استخدام مجلد داخل مجلد بعلامة / مثل: دراسة/كيمياء أو عمل/فواتير.\n")
        sb.append("أرجع النتيجة بصيغة JSON Array فقط بدون أي كلام إضافي أو علامات markdown، بالشكل:\n")
        sb.append("[{\"id\":\"FILE_ID\",\"folder\":\"مسار المجلد\"}]\n\n")
        sb.append("الملفات:\n")
        for (it in items.take(150)) {
            sb.append("- id=${it.id} | name=${it.name} | type=${it.category} | ext=${it.ext}\n")
        }
        val raw = askText(ctx, sb.toString())
            .replace("```json", "")
            .replace("```", "")
            .trim()
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start < 0 || end <= start) throw RuntimeException("لم يرجع Gemini صيغة تصنيف صالحة:\n$raw")
        val arr = JSONArray(raw.substring(start, end + 1))
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("id").trim()
            val folder = o.optString("folder").trim()
            if (id.isNotEmpty() && folder.isNotEmpty()) {
                out.add(id to folder)
            }
        }
        return out
    }
}
