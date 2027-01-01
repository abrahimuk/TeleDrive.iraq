package app.teledrive

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.*
import android.widget.*
import org.drinkless.tdlib.TdApi

class GalleryActivity : Activity() {
    private val categories = listOf("الاستوديو", "الكل", "الصور", "الفيديو", "الموسيقى", "المستندات", "المضغوطة", "أخرى")
    private val sorts = listOf("الأحدث", "الأقدم", "الاسم", "الحجم")
    private var all = listOf<Item>()
    private var shown = listOf<Item>()
    private lateinit var grid: GridView
    private lateinit var category: Spinner
    private lateinit var sort: Spinner

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        fun spinner(values: List<String>) = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, values)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) = refresh()
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        category = spinner(categories); sort = spinner(sorts)
        grid = GridView(this).apply {
            setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            fitsSystemWindows = true
            addView(category); addView(sort); addView(grid)
        })
    }
    override fun onResume() {
        super.onResume()
        Thread {
            try {
                val items = Library.list()
                runOnUiThread { all = items; refresh() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show() }
            }
        }.start()
    }
    private fun refresh() {
        if (!::grid.isInitialized || !::sort.isInitialized) return
        val c = categories[category.selectedItemPosition.coerceAtLeast(0)]
        val list = all.filter { c == "الكل" || it.category == c || (c == "الاستوديو" && it.category in listOf("الصور", "الفيديو")) }
        shown = when (sort.selectedItemPosition) {
            1 -> list.sortedBy { it.date }
            2 -> list.sortedBy { it.name.lowercase() }
            3 -> list.sortedByDescending { it.size }
            else -> list.sortedByDescending { it.date }
        }
        grid.numColumns = if (c == "الاستوديو" || c == "الصور" || c == "الفيديو") 3 else 1
        grid.adapter = object : ArrayAdapter<Item>(this, 0, shown) {
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val item = shown[i]
                val image = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageResource(android.R.drawable.ic_menu_gallery)
                    tag = item.id
                }
                item.thumb?.let { thumbnail(it, image) }
                return LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(8, 8, 8, 8)
                    addView(image, LinearLayout.LayoutParams(-1, 260))
                    addView(TextView(context).apply {
                        maxLines = 2
                        text = "${item.name}\n${DateFormat.format("yyyy-MM-dd", item.date)}  ${Formatter.formatFileSize(context, item.size)}"
                    })
                }
            }
        }
    }
    private fun thumbnail(file: TdApi.File, view: ImageView) {
        Thread {
            runCatching {
                val done = Tg.call(TdApi.DownloadFile(file.id, 1, 0, 0, true)) as TdApi.File
                val bitmap = BitmapFactory.decodeFile(done.local.path)
                runOnUiThread { view.setImageBitmap(bitmap) }
            }
        }.start()
    }
    private fun open(item: Item) {
        if (item.category in listOf("الصور", "الفيديو", "الموسيقى")) {
            ViewerActivity.item = item
            startActivity(Intent(this, ViewerActivity::class.java))
        } else runCatching {
            val uri = DocumentsContract.buildDocumentUri("app.teledrive.documents", item.id)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { Toast.makeText(this, "لا يوجد تطبيق يفتح هذا الملف", Toast.LENGTH_LONG).show() }
    }
}
