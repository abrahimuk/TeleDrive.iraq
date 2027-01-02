package app.teledrive

import android.content.Context
import org.drinkless.tdlib.TdApi
import java.io.File

object CacheCleaner {
    const val MAX_AGE_MS = 2L * 24L * 60L * 60L * 1000L // يومان
    const val MAX_AGE_SECONDS = 2 * 24 * 60 * 60

    /** ينظّف الملفات المؤقتة الأقدم من يومين دون المساس ببيانات تسجيل الدخول أو القناة. */
    fun cleanOldCache(ctx: Context, maxAgeMs: Long = MAX_AGE_MS, onDone: ((freedBytes: Long, deletedCount: Int) -> Unit)? = null) {
        Thread {
            val cutoff = System.currentTimeMillis() - maxAgeMs
            var freed = 0L
            var deleted = 0

            fun sweep(dir: File?) {
                if (dir == null || !dir.exists()) return
                dir.walkBottomUp().forEach { f ->
                    if (f.isFile && f.lastModified() in 1L..cutoff) {
                        val size = f.length()
                        if (runCatching { f.delete() }.getOrDefault(false)) {
                            freed += size
                            deleted++
                        }
                    }
                }
            }

            // 1) كاش التطبيق العام وملفات الرفع/الدمج/Gemini المؤقتة
            sweep(ctx.cacheDir)
            sweep(ctx.externalCacheDir)

            // 2) مجلدات الوسائط المؤقتة لـ TDLib فقط (دون المساس بقاعدة بيانات الجلسة!)
            val mediaDirs = listOf(
                "documents", "photos", "videos", "music",
                "thumbnails", "temp", "animations", "voice", "video_notes", "stickers"
            )
            val tdRoot = File(ctx.filesDir, "tdlib")
            for (name in mediaDirs) {
                sweep(File(tdRoot, name))
            }
            // وبالمثل لو كان مسار TDLib مباشرة داخل filesDir
            for (name in mediaDirs) {
                val d = File(ctx.filesDir, name)
                if (d.exists() && d.isDirectory) sweep(d)
            }

            // 3) إبلاغ TDLib أيضاً بتنظيف أي ملفات أقدم من يومين
            runCatching {
                if (Tg.chatId != 0L) {
                    val ttl = (maxAgeMs / 1000L).toInt()
                    Tg.call(
                        TdApi.OptimizeStorage(
                            0,
                            ttl,
                            0,
                            0,
                            emptyArray<TdApi.FileType>(),
                            LongArray(0),
                            LongArray(0),
                            false,
                            20
                        )
                    )
                }
            }

            if (onDone != null) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    onDone(freed, deleted)
                }
            }
        }.start()
    }
}
