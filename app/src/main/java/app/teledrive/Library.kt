package app.teledrive

import android.webkit.MimeTypeMap
import org.drinkless.tdlib.TdApi

class Item(val name: String, val mime: String, val parts: List<TdApi.Document>,
           val id: String, val date: Long, val thumb: TdApi.File?) {
    val size = parts.sumOf { it.document.size }
    val category = when {
        mime.startsWith("image/") -> "الصور"
        mime.startsWith("video/") -> "الفيديو"
        mime.startsWith("audio/") -> "الموسيقى"
        name.substringAfterLast('.').lowercase() in listOf("zip", "rar", "7z", "tar", "gz") -> "المضغوطة"
        name.substringAfterLast('.').lowercase() in
            listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv") -> "المستندات"
        else -> "أخرى"
    }
}

object Library {
    // تجمع أجزاء الملف الواحد؛ تستدعى من خيط خلفي
    fun list(): List<Item> {
        Tg.awaitReady()
        val all = mutableListOf<TdApi.Message>()
        var from = 0L
        do {
            val page = Tg.call(TdApi.SearchChatMessages(Tg.chatId, null, Tg.TAG, null, from, 0, 100, null))
                as TdApi.FoundChatMessages
            all += page.messages.filter { it.content is TdApi.MessageDocument }
            from = page.nextFromMessageId
        } while (from != 0L)
        fun words(m: TdApi.Message) = (m.content as TdApi.MessageDocument).caption.text.split(" ")
        return all.groupBy { words(it).getOrNull(1) ?: it.id.toString() }.values.mapNotNull { g ->
            if (g.size != (words(g[0]).getOrNull(3)?.toIntOrNull() ?: 1)) return@mapNotNull null
            val sorted = g.sortedBy { words(it).getOrNull(2)?.toIntOrNull() ?: 1 }
            val docs = sorted.map { (it.content as TdApi.MessageDocument).document }
            val name = if (docs.size > 1) docs[0].fileName.substringBeforeLast(".part") else docs[0].fileName
            val mime = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(name.substringAfterLast('.').lowercase()) ?: docs[0].mimeType
            Item(name, mime, docs, sorted.joinToString(",") { it.id.toString() },
                sorted[0].date * 1000L, docs[0].thumbnail?.file)
        }
    }
}
