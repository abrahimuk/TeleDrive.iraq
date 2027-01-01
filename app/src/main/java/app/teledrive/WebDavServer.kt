package app.teledrive

import android.content.Context
import org.drinkless.tdlib.TdApi
import java.io.*
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

/**
 * خادم WebDAV محلي آمن (127.0.0.1:8080) يسمح بربط Tele Drive داخل
 * تطبيقات إدارة الملفات مثل مدير الملفات + (File Manager Plus) وSolid Explorer وMixPlorer.
 */
object WebDavServer {
    const val PORT = 8080
    const val URL = "http://127.0.0.1:$PORT/"
    private const val CAPACITY = 1_000_000L * 1_000_000_000L // 1,000,000 GB

    @Volatile var running = false
        private set
    private var server: ServerSocket? = null
    private lateinit var appCtx: Context
    private val pool = Executors.newCachedThreadPool()

    private fun httpDate(ms: Long): String =
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }.format(Date(ms))

    private fun xmlEscape(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;")

    private fun encodePath(name: String): String =
        URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    @Synchronized fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        if (running) return
        Thread {
            try {
                val ss = ServerSocket(PORT, 16, InetAddress.getByName("127.0.0.1"))
                server = ss
                running = true
                while (running && !ss.isClosed) {
                    val client = ss.accept()
                    pool.execute { handle(client) }
                }
            } catch (_: Exception) {
                running = false
            }
        }.start()
    }

    @Synchronized fun stop() {
        running = false
        runCatching { server?.close() }
        server = null
    }

    private fun handle(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 60_000
                val input = BufferedInputStream(s.getInputStream())
                val out = BufferedOutputStream(s.getOutputStream())

                val requestLine = readLineAscii(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase(Locale.US)
                val rawPath = parts[1].substringBefore("?")
                val decodedName = URLDecoder.decode(rawPath, "UTF-8").trim('/').replace('/', '_')

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLineAscii(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase(Locale.US)] =
                        line.substring(idx + 1).trim()
                }

                // تجاهل جسم الطلب لطلبات PROPFIND
                val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
                val depth = headers["depth"] ?: "1"

                when (method) {
                    "OPTIONS" -> {
                        sendHeaders(out, "200 OK", mapOf(
                            "DAV" to "1, 2",
                            "MS-Author-Via" to "DAV",
                            "Allow" to "OPTIONS, GET, HEAD, PUT, DELETE, PROPFIND",
                            "Content-Length" to "0"
                        ))
                        out.flush()
                    }
                    "PROPFIND" -> {
                        if (contentLength > 0 && contentLength < 65536) {
                            input.skip(contentLength)
                        }
                        handlePropfind(out, rawPath, decodedName, depth)
                    }
                    "GET", "HEAD" -> handleGet(out, decodedName, method == "HEAD")
                    "PUT" -> handlePut(input, out, decodedName, contentLength)
                    "DELETE" -> handleDelete(out, decodedName)
                    "MKCOL" -> sendText(out, "405 Method Not Allowed", "Folders not supported yet")
                    else -> sendText(out, "405 Method Not Allowed", "Unsupported method: $method")
                }
            } catch (_: Exception) {
                // تجاهل انقطاع الاتصال من طرف تطبيق الملفات
            }
        }
    }

    private fun handlePropfind(out: BufferedOutputStream, rawPath: String, decodedName: String, depth: String) {
        val items = runCatching {
            Tg.awaitReady()
            if (Tg.chatId != 0L) Library.list() else emptyList()
        }.getOrDefault(emptyList())

        val used = items.sumOf { it.size }
        val avail = (CAPACITY - used).coerceAtLeast(0L)
        val xml = StringBuilder()
        xml.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        xml.append("<D:multistatus xmlns:D=\"DAV:\">")

        val isRoot = rawPath == "/" || decodedName.isEmpty()
        if (isRoot) {
            xml.append("<D:response><D:href>/</D:href><D:propstat><D:prop>")
            xml.append("<D:displayname>Tele Drive</D:displayname>")
            xml.append("<D:resourcetype><D:collection/></D:resourcetype>")
            xml.append("<D:quota-used-bytes>$used</D:quota-used-bytes>")
            xml.append("<D:quota-available-bytes>$avail</D:quota-available-bytes>")
            xml.append("</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")

            if (depth != "0") {
                for (item in items) {
                    xml.append(filePropXml(item))
                }
            }
        } else {
            val found = items.firstOrNull { it.name == decodedName }
            if (found == null) {
                xml.append("</D:multistatus>")
                sendText(out, "404 Not Found", "Not Found")
                return
            }
            xml.append(filePropXml(found))
        }
        xml.append("</D:multistatus>")
        val bytes = xml.toString().toByteArray(Charsets.UTF_8)
        sendHeaders(out, "207 Multi-Status", mapOf(
            "Content-Type" to "application/xml; charset=utf-8",
            "Content-Length" to bytes.size.toString()
        ))
        out.write(bytes)
        out.flush()
    }

    private fun filePropXml(item: Item): String {
        val href = "/" + encodePath(item.name)
        val mime = if (item.mime.isBlank()) "application/octet-stream" else item.mime
        return buildString {
            append("<D:response><D:href>").append(href).append("</D:href><D:propstat><D:prop>")
            append("<D:displayname>").append(xmlEscape(item.name)).append("</D:displayname>")
            append("<D:resourcetype/>")
            append("<D:getcontentlength>").append(item.size).append("</D:getcontentlength>")
            append("<D:getcontenttype>").append(xmlEscape(mime)).append("</D:getcontenttype>")
            append("<D:getlastmodified>").append(httpDate(item.date)).append("</D:getlastmodified>")
            append("</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>")
        }
    }

    private fun handleGet(out: BufferedOutputStream, name: String, headOnly: Boolean) {
        if (name.isEmpty()) {
            sendText(out, "200 OK", "Tele Drive WebDAV Server is running (1,000,000 GB)")
            return
        }
        val item = runCatching {
            Tg.awaitReady()
            Library.list().firstOrNull { it.name == name }
        }.getOrNull()
        if (item == null) {
            sendText(out, "404 Not Found", "File not found")
            return
        }
        val mime = if (item.mime.isBlank()) "application/octet-stream" else item.mime
        sendHeaders(out, "200 OK", mapOf(
            "Content-Type" to mime,
            "Content-Length" to item.size.toString(),
            "Last-Modified" to httpDate(item.date)
        ))
        if (headOnly) { out.flush(); return }

        val buf = ByteArray(64 * 1024)
        for (doc in item.parts) {
            val f = Tg.call(TdApi.DownloadFile(doc.document.id, 32, 0, 0, true), 7200) as TdApi.File
            FileInputStream(f.local.path).use { fis ->
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            }
        }
        out.flush()
    }

    private fun handlePut(input: BufferedInputStream, out: BufferedOutputStream, name: String, length: Long) {
        if (name.isEmpty()) {
            sendText(out, "400 Bad Request", "Invalid filename")
            return
        }
        try {
            val dir = File(appCtx.filesDir, "up/" + UUID.randomUUID()).apply { mkdirs() }
            val target = File(dir, name)
            target.outputStream().use { fos ->
                val buf = ByteArray(64 * 1024)
                var remaining = if (length > 0) length else Long.MAX_VALUE
                while (remaining > 0) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                    if (length > 0) remaining -= n
                }
            }
            if (target.length() > 0) {
                Tg.awaitReady()
                Tg.upload(target)
            } else {
                target.delete()
            }
            dir.delete()
            sendHeaders(out, "201 Created", mapOf("Content-Length" to "0"))
            out.flush()
        } catch (e: Exception) {
            sendText(out, "500 Internal Server Error", e.message ?: "Upload failed")
        }
    }

    private fun handleDelete(out: BufferedOutputStream, name: String) {
        val item = runCatching {
            Tg.awaitReady()
            Library.list().firstOrNull { it.name == name }
        }.getOrNull()
        if (item == null) {
            sendText(out, "404 Not Found", "File not found")
            return
        }
        runCatching {
            Tg.call(TdApi.DeleteMessages(Tg.chatId, item.id.split(",").map { it.toLong() }.toLongArray(), true))
            Tg.onFiles()
        }
        sendHeaders(out, "204 No Content", mapOf("Content-Length" to "0"))
        out.flush()
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString("ISO-8859-1")
    }

    private fun sendHeaders(out: BufferedOutputStream, status: String, headers: Map<String, String>) {
        val sb = StringBuilder("HTTP/1.1 $status\r\n")
        for ((k, v) in headers) sb.append("$k: $v\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun sendText(out: BufferedOutputStream, status: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        sendHeaders(out, status, mapOf(
            "Content-Type" to "text/plain; charset=utf-8",
            "Content-Length" to bytes.size.toString()
        ))
        out.write(bytes)
        out.flush()
    }
}
