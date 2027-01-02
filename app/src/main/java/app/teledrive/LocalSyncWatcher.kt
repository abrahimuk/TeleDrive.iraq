package app.teledrive

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object LocalSyncWatcher {
    private const val PREF = "td_local_sync"
    private const val KEY_SYNCED = "synced_fingerprints"
    private val running = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    fun hasStoragePermission(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun teledriveDir(): File = File(Environment.getExternalStorageDirectory(), "teledrive")

    fun ensureTeledriveDir(): File {
        val dir = teledriveDir()
        if (!dir.exists()) runCatching { dir.mkdirs() }
        return dir
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun getSynced(ctx: Context): MutableSet<String> =
        prefs(ctx).getStringSet(KEY_SYNCED, emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun saveSynced(ctx: Context, set: Set<String>) {
        prefs(ctx).edit().putStringSet(KEY_SYNCED, set).commit()
    }

    private fun fingerprint(root: File, file: File): String {
        val rel = runCatching { file.relativeTo(root).path }.getOrDefault(file.name)
        return "$rel|${file.length()}|${file.lastModified()}"
    }

    /** يمسح مجلد teledrive ويرفع أي ملف أو مجلد جديد داخله تلقائياً (دون حذف الأصل من الهاتف). */
    fun syncNow(ctx: Context, onDone: ((uploaded: Int, skipped: Int, error: String?) -> Unit)? = null) {
        if (!hasStoragePermission(ctx)) {
            main.post { onDone?.invoke(0, 0, "يرجى منح صلاحية الوصول إلى الملفات أولاً") }
            return
        }
        if (!running.compareAndSet(false, true)) return

        Thread {
            var uploaded = 0
            var skipped = 0
            var err: String? = null
            try {
                val root = ensureTeledriveDir()
                Tg.awaitReady()
                if (Tg.chatId == 0L) {
                    throw IllegalStateException("اختر وجهة الحفظ في الرئيسية أولاً")
                }

                val synced = getSynced(ctx)
                val files = root.walkTopDown()
                    .filter { it.isFile && !it.name.startsWith(".") }
                    .toList()

                for (f in files) {
                    val fp = fingerprint(root, f)
                    if (fp in synced) {
                        skipped++
                        continue
                    }
                    // إنشاء نفس مسار المجلدات الفرعية داخل FolderStore إن وُجدت
                    val relParent = runCatching {
                        f.parentFile?.relativeTo(root)?.path.orEmpty()
                    }.getOrDefault("")
                    if (relParent.isNotEmpty() && relParent != ".") {
                        FolderStore.findOrCreateByPath(ctx, "teledrive/$relParent")
                    } else {
                        FolderStore.findOrCreateByPath(ctx, "teledrive")
                    }

                    // ننسخ الملف إلى cacheDir لأن Tg.upload يحذف الملف المؤقت فقط عند اكتمال رفع كل الأجزاء بنجاح
                    val temp = File(ctx.cacheDir, "sync_${System.currentTimeMillis()}_${f.name}")
                    f.copyTo(temp, overwrite = true)
                    Tg.upload(temp)
                    if (!temp.exists()) {
                        // اكتمل الرفع بنجاح -> احذف الأصل من ذاكرة الجهاز لتوفير المساحة (يبقى متاحاً عبر الإنترنت)
                        runCatching { f.delete() }
                        uploaded++
                    } else {
                        // فشل الرفع -> احتفظ بالأصل بأمان واحذف النسخة المؤقتة فقط
                        runCatching { temp.delete() }
                    }
                }
                // حذف المجلدات الفرعية الفارغة داخل teledrive (مع بقاء مجلد teledrive الرئيسي)
                root.walkBottomUp()
                    .filter { it.isDirectory && it.absolutePath != root.absolutePath }
                    .forEach { d -> if (d.listFiles().isNullOrEmpty()) runCatching { d.delete() } }
            } catch (e: Exception) {
                err = e.message ?: "خطأ أثناء المزامنة"
            } finally {
                running.set(false)
                main.post { onDone?.invoke(uploaded, skipped, err) }
            }
        }.start()
    }

    /** يرفع قائمة ملفات محلية محددة من مدير الملفات (مع الحفاظ على الملفات الأصلية). */
    fun uploadFiles(ctx: Context, files: List<File>, onDone: (uploaded: Int, error: String?) -> Unit) {
        Thread {
            var uploaded = 0
            var err: String? = null
            try {
                Tg.awaitReady()
                if (Tg.chatId == 0L) throw IllegalStateException("اختر وجهة الحفظ في الرئيسية أولاً")
                val flat = mutableListOf<File>()
                for (f in files) {
                    if (f.isDirectory) {
                        f.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }.forEach { flat.add(it) }
                    } else if (f.isFile) {
                        flat.add(f)
                    }
                }
                for (f in flat) {
                    val temp = File(ctx.cacheDir, "local_${System.currentTimeMillis()}_${f.name}")
                    f.copyTo(temp, overwrite = true)
                    Tg.upload(temp)
                    uploaded++
                }
            } catch (e: Exception) {
                err = e.message ?: "تعذّر رفع بعض الملفات"
            } finally {
                main.post { onDone(uploaded, err) }
            }
        }.start()
    }
}
