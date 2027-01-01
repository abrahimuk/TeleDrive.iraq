package app.teledrive

import android.webkit.MimeTypeMap
import org.drinkless.tdlib.TdApi

class Item(
    val name: String,
    val mime: String,
    val parts: List<TdApi.Document>,
    val id: String,
    val date: Long,
    val thumb: TdApi.File?
) {
    val size = parts.sumOf { it.document.size }
    val ext = name.trim().substringAfterLast('.', "").lowercase()
    val category: String = classify(ext, mime)

    companion object {
        val ALL_CATEGORIES = listOf(
            "الكل",
            "الصور",
            "الفيديو",
            "الموسيقى",
            "المستندات",
            "النصوص والأكواد",
            "التطبيقات",
            "المضغوطة",
            "الاستوديو",
            "أخرى"
        )

        private val imageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "ico", "raw", "dng", "tiff", "tif")
        private val videoExts = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "m4v", "ts", "mpg", "mpeg")
        private val audioExts = setOf("mp3", "m4a", "wav", "ogg", "oga", "opus", "flac", "aac", "wma", "amr", "mid", "midi")
        private val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub", "mobi", "pages", "numbers", "key", "csv", "tsv")
        private val textCodeExts = setOf(
            "txt", "log", "md", "markdown", "ini", "cfg", "conf", "env", "properties",
            "json", "xml", "yaml", "yml", "toml", "sql",
            "html", "htm", "css", "scss", "js", "ts", "jsx", "tsx", "php",
            "kt", "kts", "java", "py", "c", "cpp", "h", "hpp", "cs", "go", "rs", "rb", "swift", "dart", "sh", "bat", "ps1", "gradle"
        )
        private val appExts = setOf("apk", "xapk", "apks", "apkm", "aab", "exe", "msi", "dmg", "deb", "rpm", "appimage")
        private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "iso", "img", "cab", "jar")

        fun classify(ext: String, mime: String): String {
            val m = mime.lowercase()
            return when {
                ext in imageExts || m.startsWith("image/") -> "الصور"
                ext in videoExts || m.startsWith("video/") -> "الفيديو"
                ext in audioExts || m.startsWith("audio/") -> "الموسيقى"
                ext in appExts || m == "application/vnd.android.package-archive" -> "التطبيقات"
                ext in archiveExts || m.contains("zip") || m.contains("rar") || m.contains("7z") || m.contains("tar") || m.contains("gzip") -> "المضغوطة"
                ext in textCodeExts || m.startsWith("text/") || m == "application/json" || m == "application/xml" -> "النصوص والأكواد"
                ext in docExts || m == "application/pdf" || m.contains("word") || m.contains("excel") || m.contains("spreadsheet") || m.contains("powerpoint") || m.contains("presentation") || m.contains("document") -> "المستندات"
                else -> "أخرى"
            }
        }

        fun iconFor(category: String): String = when (category) {
            "الصور" -> "🖼"
            "الفيديو" -> "🎬"
            "الموسيقى" -> "🎵"
            "المستندات" -> "📄"
            "النصوص والأكواد" -> "📝"
            "التطبيقات" -> "📦"
            "المضغوطة" -> "🗜"
            else -> "📁"
        }

        fun badgeColorFor(category: String): Pair<Int, Int> = when (category) {
            "الصور" -> 0xFFE6F4FF.toInt() to 0xFF0066CC.toInt()
            "الفيديو" -> 0xFFF3E8FF.toInt() to 0xFF6B21A8.toInt()
            "الموسيقى" -> 0xFFFFE4EC.toInt() to 0xFFBE185D.toInt()
            "المستندات" -> 0xFFFEF3C7.toInt() to 0xFFB45309.toInt()
            "النصوص والأكواد" -> 0xFFE0F7EE.toInt() to 0xFF047857.toInt()
            "التطبيقات" -> 0xFFDCFCE7.toInt() to 0xFF15803D.toInt()
            "المضغوطة" -> 0xFFF1F5F9.toInt() to 0xFF334155.toInt()
            else -> 0xFFEAF5FF.toInt() to 0xFF00337C.toInt()
        }
    }
}

object Library {
    // تجمع أجزاء الملف الواحد؛ تستدعى من خيط خلفي
    fun list(): List<Item> {
        Tg.awaitReady()
        if (Tg.chatId == 0L) return emptyList()
        val all = mutableListOf<TdApi.Message>()
        var from = 0L
        var loops = 0
        // GetChatHistory يقرأ كل رسائل القناة فوراً ومضمون حتى لو لم تُفهرس في بحث تيليغرام
        while (loops < 30) {
            val page = Tg.call(TdApi.GetChatHistory(Tg.chatId, from, 0, 100, false)) as TdApi.Messages
            val msgs = page.messages
            if (msgs.isEmpty()) break
            for (m in msgs) {
                if (m.content is TdApi.MessageDocument) all += m
            }
            val nextFrom = msgs.last().id
            if (nextFrom == from) break
            from = nextFrom
            loops++
        }
        fun words(m: TdApi.Message): List<String> {
            val t = (m.content as TdApi.MessageDocument).caption.text.trim()
            return if (t.startsWith(Tg.TAG)) t.split(Regex("\\s+")) else emptyList()
        }
        return all.groupBy {
            val w = words(it)
            w.getOrNull(1) ?: "single_${it.id}"
        }.values.mapNotNull { g ->
            val w0 = words(g[0])
            val expected = w0.getOrNull(3)?.toIntOrNull() ?: 1
            if (w0.isNotEmpty() && g.size != expected) return@mapNotNull null
            val sorted = g.sortedBy { words(it).getOrNull(2)?.toIntOrNull() ?: 1 }
            val docs = sorted.map { (it.content as TdApi.MessageDocument).document }
            val name = if (docs.size > 1) docs[0].fileName.substringBeforeLast(".part") else docs[0].fileName
            val ext = name.trim().substringAfterLast('.', "").lowercase()
            val guessedMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            val mime = when {
                !guessedMime.isNullOrBlank() -> guessedMime
                docs[0].mimeType.isNotBlank() -> docs[0].mimeType
                ext == "txt" || ext == "md" || ext == "log" -> "text/plain"
                else -> "application/octet-stream"
            }
            Item(
                name, mime, docs,
                sorted.joinToString(",") { it.id.toString() },
                sorted[0].date * 1000L,
                docs[0].thumbnail?.file
            )
        }
    }
}
