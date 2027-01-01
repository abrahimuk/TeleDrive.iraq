package app.teledrive

import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID

class DriveProvider : DocumentsProvider() {
    private val capacity = 1_000_000L * 1_000_000_000L
    private val thread by lazy { HandlerThread("upload").apply { start() } }
    private val auth = "app.teledrive.documents"
    private val rootCols = arrayOf(
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY,
        Root.COLUMN_ICON, Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES,
        Root.COLUMN_AVAILABLE_BYTES, Root.COLUMN_CAPACITY_BYTES
    )
    private val cols = arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS
    )

    override fun onCreate(): Boolean {
        runCatching { Tg.start(context!!) }
        Tg.onFiles = {
            context!!.contentResolver.notifyChange(
                DocumentsContract.buildChildDocumentsUri(auth, "root"), null
            )
        }
        return true
    }

    override fun queryRoots(projection: Array<out String>?): MatrixCursor {
        val cursor = MatrixCursor(projection ?: rootCols)
        val values = mapOf<String, Any>(
            Root.COLUMN_ROOT_ID to "drive",
            Root.COLUMN_DOCUMENT_ID to "root",
            Root.COLUMN_TITLE to "Tele Drive",
            Root.COLUMN_SUMMARY to "تخزين تيليغرام السحابي",
            Root.COLUMN_ICON to R.mipmap.ic_launcher,
            Root.COLUMN_FLAGS to Root.FLAG_SUPPORTS_CREATE,
            Root.COLUMN_MIME_TYPES to "*/*",
            Root.COLUMN_AVAILABLE_BYTES to capacity,
            Root.COLUMN_CAPACITY_BYTES to capacity
        )
        cursor.addRow(cursor.columnNames.map { values[it] })
        return cursor
    }

    private fun MatrixCursor.row(id: String, name: String, mime: String, size: Long, time: Long, flags: Int) {
        val values = mapOf(
            cols[0] to id, cols[1] to name, cols[2] to mime,
            cols[3] to size, cols[4] to time, cols[5] to flags
        )
        addRow(columnNames.map { values[it] })
    }

    private fun doc(m: TdApi.Message) = (m.content as TdApi.MessageDocument).document

    private fun MatrixCursor.file(parts: List<TdApi.Message>) {
        val d = doc(parts[0])
        val name = if (parts.size > 1) d.fileName.substringBeforeLast(".part") else d.fileName
        row(
            parts.joinToString(",") { it.id.toString() }, name,
            d.mimeType.ifEmpty { "application/octet-stream" },
            parts.sumOf { doc(it).document.size },
            parts[0].date * 1000L, Document.FLAG_SUPPORTS_DELETE
        )
    }

    private fun pending(id: String) = File(context!!.filesDir, "up/" + id.removePrefix("new:"))
    private fun messages(id: String) =
        id.split(",").map { Tg.call(TdApi.GetMessage(Tg.chatId, it.toLong())) as TdApi.Message }

    private fun caption(m: TdApi.Message) = (m.content as TdApi.MessageDocument).caption.text.split(" ")
    private fun download(m: TdApi.Message) =
        Tg.call(TdApi.DownloadFile(doc(m).document.id, 32, 0, 0, true), 7200) as TdApi.File

    override fun queryDocument(id: String, projection: Array<out String>?) =
        MatrixCursor(projection ?: cols).apply {
            when {
                id == "root" -> row(id, "Tele Drive", Document.MIME_TYPE_DIR, 0, 0, Document.FLAG_DIR_SUPPORTS_CREATE)
                id.startsWith("new:") -> pending(id).let {
                    row(id, it.name, "application/octet-stream", it.length(), it.lastModified(), Document.FLAG_SUPPORTS_WRITE)
                }
                else -> runCatching {
                    Tg.awaitReady()
                    if (Tg.chatId != 0L) file(messages(id))
                }
            }
        }

    override fun queryChildDocuments(parent: String, projection: Array<out String>?, sort: String?) =
        MatrixCursor(projection ?: cols).apply {
            try {
                Tg.awaitReady()
                if (Tg.chatId != 0L) {
                    var from = 0L
                    var loops = 0
                    val all = mutableListOf<TdApi.Message>()
                    while (loops < 30) {
                        val page = Tg.call(TdApi.GetChatHistory(Tg.chatId, from, 0, 100, false)) as TdApi.Messages
                        val msgs = page.messages
                        if (msgs.isEmpty()) break
                        all += msgs.filter { it.content is TdApi.MessageDocument }
                        val nextFrom = msgs.last().id
                        if (nextFrom == from) break
                        from = nextFrom
                        loops++
                    }
                    all.groupBy {
                        val c = caption(it)
                        if (c.firstOrNull() == Tg.TAG) c.getOrNull(1) ?: it.id.toString() else "single_${it.id}"
                    }.values.forEach { g ->
                        val c0 = caption(g[0])
                        val count = if (c0.firstOrNull() == Tg.TAG) c0.getOrNull(3)?.toIntOrNull() ?: 1 else 1
                        if (g.size == count) file(g.sortedBy {
                            val ci = caption(it)
                            if (ci.firstOrNull() == Tg.TAG) ci.getOrNull(2)?.toIntOrNull() ?: 1 else 1
                        })
                    }
                }
            } catch (_: Exception) {
                // تجنب إغلاق مدير الملفات إذا لم يكتمل الاتصال بعد
            }
            setNotificationUri(context!!.contentResolver, DocumentsContract.buildChildDocumentsUri(auth, parent))
        }

    override fun createDocument(parent: String, mime: String, name: String): String {
        require(mime != Document.MIME_TYPE_DIR) { "المجلدات غير مدعومة بعد" }
        val id = "new:" + UUID.randomUUID() + "/" + name.replace('/', '_')
        pending(id).apply { parentFile!!.mkdirs(); createNewFile() }
        return id
    }

    override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        Tg.awaitReady()
        if (id.startsWith("new:")) {
            val file = pending(id)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode), Handler(thread.looper)) { e ->
                if (e == null && mode.contains('w') && file.length() > 0) Tg.upload(file)
            }
        }
        require(mode == "r") { "التعديل غير مدعوم بعد" }
        val parts = messages(id)
        val out: File
        if (parts.size == 1) out = File(download(parts[0]).local.path)
        else {
            out = File(context!!.cacheDir, "join_" + parts[0].id)
            if (out.length() != parts.sumOf { doc(it).document.size }) out.outputStream().use { o ->
                parts.forEach { m ->
                    val f = download(m)
                    File(f.local.path).inputStream().use { it.copyTo(o) }
                    Tg.call(TdApi.DeleteFile(f.id))
                }
            }
        }
        return ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun deleteDocument(id: String) {
        Tg.awaitReady()
        Tg.call(TdApi.DeleteMessages(Tg.chatId, id.split(",").map { it.toLong() }.toLongArray(), true))
        Tg.onFiles()
    }
}
