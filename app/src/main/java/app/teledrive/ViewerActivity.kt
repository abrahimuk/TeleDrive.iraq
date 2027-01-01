package app.teledrive

import android.app.Activity
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.*
import org.drinkless.tdlib.TdApi

// يقرأ من تيليجرام المقطع المطلوب فقط، حتى لو كان الملف مقسما
class Stream(private val item: Item) : MediaDataSource() {
    override fun getSize() = item.size
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        var start = 0L
        for (doc in item.parts) {
            val length = doc.document.size
            if (position < start + length) {
                val at = position - start
                val count = minOf(size.toLong(), length - at)
                return runCatching {
                    val ahead = minOf(maxOf(count, 1_048_576L), length - at)
                    Tg.call(TdApi.DownloadFile(doc.document.id, 32, at, ahead, true), 60)
                    val data = (Tg.call(TdApi.ReadFilePart(doc.document.id, at, count)) as TdApi.Data).data
                    data.copyInto(buffer, offset)
                    data.size
                }.getOrDefault(-1)
            }
            start += length
        }
        return -1
    }
    override fun close() {}
}

class ViewerActivity : Activity() {
    companion object { var item: Item? = null }
    private var player: MediaPlayer? = null
    private var current: Item? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val file = item ?: return finish()
        current = file
        title = file.name
        if (file.category == "الصور") {
            val view = ImageView(this)
            setContentView(view)
            Thread {
                runCatching {
                    val done = Tg.call(TdApi.DownloadFile(file.parts[0].document.id, 32, 0, 0, true), 300) as TdApi.File
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(done.local.path, o)
                    o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 2048)
                    o.inJustDecodeBounds = false
                    val bitmap = BitmapFactory.decodeFile(done.local.path, o)
                    runOnUiThread { view.setImageBitmap(bitmap) }
                }
            }.start()
            return
        }
        val surface = SurfaceView(this)
        val button = Button(this).apply {
            text = "تشغيل / إيقاف"
            setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.start() } }
        }
        setContentView(FrameLayout(this).apply {
            addView(surface, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        })
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {
                player = MediaPlayer().apply {
                    setDisplay(h)
                    setDataSource(Stream(file))
                    setOnPreparedListener { it.start() }
                    setOnVideoSizeChangedListener { _, w, height ->
                        val root = surface.parent as FrameLayout
                        if (w > 0 && height > 0) {
                            val s = minOf(root.width.toFloat() / w, root.height.toFloat() / height)
                            surface.layoutParams = FrameLayout.LayoutParams((w * s).toInt(), (height * s).toInt(), Gravity.CENTER)
                        }
                    }
                    prepareAsync()
                }
            }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, height: Int) {}
            override fun surfaceDestroyed(h: SurfaceHolder) { player?.release(); player = null }
        })
    }
    override fun onDestroy() {
        super.onDestroy()
        // حذف النسخة المؤقتة حتى لا تملأ الهاتف
        current?.parts?.forEach { Tg.send(TdApi.DeleteFile(it.document.id)) }
    }
}
