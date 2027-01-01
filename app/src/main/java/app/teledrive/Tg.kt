package app.teledrive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object Tg {
    const val TAG = "#teledrive"
    private lateinit var app: Context
    private var client: Client? = null
    @Volatile var state: TdApi.AuthorizationState? = null
    @Volatile var chatId = 0L
    @Volatile private var ready = CountDownLatch(1)
    var onChange: () -> Unit = {}
    var onError: (String) -> Unit = {}
    var onFiles: () -> Unit = {}
    private val main = Handler(Looper.getMainLooper())

    @Synchronized fun start(c: Context) {
        app = c.applicationContext
        val savedId = prefs().getLong("chat", 0)
        if (savedId != 0L && chatId == 0L) chatId = savedId
        if (client == null) create()
    }
    private fun create() {
        client = Client.create({ update(it) }, null, null)
    }
    fun send(f: TdApi.Function<*>) {
        client?.send(f) { r -> if (r is TdApi.Error) main.post { onError(r.message) } }
    }
    fun call(f: TdApi.Function<*>, seconds: Long = 30): TdApi.Object {
        val latch = CountDownLatch(1)
        var out: TdApi.Object? = null
        client!!.send(f) { out = it; latch.countDown() }
        check(latch.await(seconds, TimeUnit.SECONDS)) { "انتهت مهلة الاتصال" }
        val r = out!!
        if (r is TdApi.Error) error(r.message)
        return r
    }
    fun awaitReady() = check(ready.await(30, TimeUnit.SECONDS)) { "افتح التطبيق وسجل الدخول" }

    fun setParameters() {
        val (id, hash) = Keys.load(app) ?: return
        send(TdApi.SetTdlibParameters(false, File(app.filesDir, "td").path,
            File(app.filesDir, "tdfiles").path, ByteArray(0), true, true, true, false,
            id, hash, "ar", Build.MODEL, Build.VERSION.RELEASE, "0.1"))
        ProxyManager.load(app)?.let { cfg ->
            send(TdApi.AddProxy(cfg.server, cfg.port, true, cfg.toTdType()))
        }
    }
    private fun prefs() = app.getSharedPreferences("dest", Context.MODE_PRIVATE)
    private fun restore() {
        val id = prefs().getLong("chat", 0)
        if (id != 0L) {
            chatId = id
            ready.countDown()
            WebDavServer.start(app)
            main.post { onChange() }
            onFiles()
            client?.send(TdApi.GetChat(id)) { r ->
                if (r is TdApi.Chat) {
                    chatId = r.id
                    prefs().edit().putLong("chat", r.id).commit()
                }
            }
        }
    }
    private fun use(id: Long, kind: String = "") {
        chatId = id
        val ed = prefs().edit().putLong("chat", id)
        if (kind.isNotEmpty()) ed.putString("kind", kind)
        ed.commit()
        ready.countDown()
        WebDavServer.start(app)
        main.post { onChange() }
        onFiles()
    }
    fun clearDestination() {
        chatId = 0
        prefs().edit().clear().commit()
        ready = CountDownLatch(1)
        main.post { onChange() }
        onFiles()
    }
    private fun savedMessages(): Long {
        val me = call(TdApi.GetMe()) as TdApi.User
        return (call(TdApi.CreatePrivateChat(me.id, false)) as TdApi.Chat).id
    }
    private fun isMyTeleDriveChannel(id: Long): Boolean {
        return try {
            val chat = call(TdApi.GetChat(id)) as TdApi.Chat
            val type = chat.type as? TdApi.ChatTypeSupergroup ?: return false
            val group = call(TdApi.GetSupergroup(type.supergroupId)) as TdApi.Supergroup
            chat.title == "Tele Drive" && type.isChannel && group.status is TdApi.ChatMemberStatusCreator
        } catch (_: Exception) {
            false
        }
    }
    private fun channel(): Long {
        val savedId = prefs().getLong("chat", 0)
        if (savedId != 0L && prefs().getString("kind", "") == "channel" && isMyTeleDriveChannel(savedId)) {
            return savedId
        }
        val candidateIds = linkedSetOf<Long>()
        runCatching {
            val local = call(TdApi.GetChats(TdApi.ChatListMain(), 100)) as TdApi.Chats
            candidateIds.addAll(local.chatIds.toList())
        }
        runCatching {
            val s1 = call(TdApi.SearchChats("Tele Drive", 50)) as TdApi.Chats
            candidateIds.addAll(s1.chatIds.toList())
        }
        runCatching {
            val s2 = call(TdApi.SearchChatsOnServer("Tele Drive", 50)) as TdApi.Chats
            candidateIds.addAll(s2.chatIds.toList())
        }
        for (id in candidateIds) {
            if (isMyTeleDriveChannel(id)) return id
        }
        return (call(TdApi.CreateNewSupergroupChat("Tele Drive", false, true, "ملفاتي", null, 0, false)) as TdApi.Chat).id
    }
    private fun bot(username: String): Long {
        val chat = call(TdApi.SearchPublicChat(username.removePrefix("@"))) as TdApi.Chat
        val type = chat.type as? TdApi.ChatTypePrivate ?: error("هذا ليس بوت")
        val user = call(TdApi.GetUser(type.userId)) as TdApi.User
        check(user.type is TdApi.UserTypeBot) { "هذا ليس بوت" }
        return chat.id
    }
    fun choose(kind: String, botName: String = "") {
        Thread {
            try {
                use(when (kind) { "channel" -> channel(); "bot" -> bot(botName); else -> savedMessages() }, kind)
            } catch (e: Exception) {
                main.post { onError(e.message ?: "تعذر الاختيار") }
            }
        }.start()
    }
    fun changeKeys() {
        Keys.clear(app)
        clearDestination()
        send(if (state is TdApi.AuthorizationStateReady) TdApi.LogOut() else TdApi.Close())
    }
    private const val PART = 1_900_000_000L
    private val results = ConcurrentHashMap<Long, CompletableFuture<String>>()
    private fun result(id: Long) = results.getOrPut(id) { CompletableFuture<String>() }
    @Volatile private var fileId = 0
    private var name = ""
    private var total = 0L
    private var done = 0L
    private var percent = -1

    fun upload(file: File) {
        name = file.name; total = file.length(); done = 0; percent = -1
        val count = ((total + PART - 1) / PART).toInt()
        val group = UUID.randomUUID().toString()
        try {
            for (i in 0 until count) {
                val size = minOf(PART, total - done)
                val part = if (count == 1) file else File(file.parentFile, "$name.part${i + 1}")
                if (count > 1) RandomAccessFile(file, "r").use { src ->
                    part.outputStream().use { out ->
                        src.channel.transferFully(done, size, out.channel)
                    }
                }
                val doc = TdApi.InputMessageDocument(TdApi.InputFileLocal(part.path), null, true,
                    TdApi.FormattedText("$TAG $group ${i + 1} $count", emptyArray()))
                val m = call(TdApi.SendMessage(chatId, null, null, null, null, doc)) as TdApi.Message
                fileId = (m.content as TdApi.MessageDocument).document.document.id
                val error = result(m.id).get()
                results.remove(m.id)
                check(error.isEmpty()) { error }
                done += size
                if (count > 1) part.delete()
            }
            file.delete()
            notice("اكتمل رفع $name", 100)
            onFiles()
        } catch (e: Exception) {
            notice("فشل رفع $name", 0)
            main.post { onError(e.message ?: "فشل الرفع") }
        }
    }
    private fun FileChannel.transferFully(start: Long, size: Long, to: FileChannel) {
        var n = 0L
        while (n < size) n += transferTo(start + n, size - n, to)
    }
    private fun notice(text: String, p: Int) {
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("up", "الرفع", NotificationManager.IMPORTANCE_LOW))
        nm.notify(1, Notification.Builder(app, "up").setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(text).setContentText("$p%").setProgress(100, p, false)
            .setOnlyAlertOnce(true).build())
    }
    private fun update(u: TdApi.Object) {
        when (u) {
            is TdApi.UpdateAuthorizationState -> {
                state = u.authorizationState
                when (state) {
                    is TdApi.AuthorizationStateWaitTdlibParameters -> setParameters()
                    is TdApi.AuthorizationStateReady -> restore()
                    is TdApi.AuthorizationStateClosed -> { ready = CountDownLatch(1); create() }
                    else -> {}
                }
                main.post { onChange() }
            }
            is TdApi.UpdateMessageSendSucceeded -> result(u.oldMessageId).complete("")
            is TdApi.UpdateMessageSendFailed -> result(u.oldMessageId).complete(u.error.message)
            is TdApi.UpdateFile -> if (u.file.id == fileId && total > 0) {
                val p = ((done + u.file.remote.uploadedSize) * 100 / total).toInt()
                if (p > percent) { percent = p; notice("رفع $name", p) }
            }
        }
    }
}
