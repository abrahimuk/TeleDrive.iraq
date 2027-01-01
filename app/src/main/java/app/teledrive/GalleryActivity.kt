package app.teledrive

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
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
    private lateinit var emptyView: TextView
    private lateinit var category: Spinner
    private lateinit var sort: Spinner

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BrandUi.NAVY
        window.navigationBarColor = BrandUi.BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(BrandUi.BG)
        }

        // ====== ترويسة الاستوديو ======
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BrandUi.headerDrawable(this@GalleryActivity)
            setPadding(BrandUi.dp(this@GalleryActivity, 16), BrandUi.dp(this@GalleryActivity, 22),
                BrandUi.dp(this@GalleryActivity, 16), BrandUi.dp(this@GalleryActivity, 20))
        }
        val backBtn = TextView(this).apply {
            text = "→"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@GalleryActivity, 0x26FFFFFF, 12)
            setPadding(BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 6))
            setOnClickListener { finish() }
        }
        header.addView(backBtn)
        header.addView(BrandUi.hSpace(this, 12))
        header.addView(TextView(this).apply {
            text = "الاستوديو وملفاتي"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))

        root.addView(header)

        // ====== شريط الفلترة والترتيب ======
        fun spinner(values: List<String>) = Spinner(this).apply {
            background = BrandUi.roundedCard(this@GalleryActivity, BrandUi.SURFACE, 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(this@GalleryActivity, 8), BrandUi.dp(this@GalleryActivity, 4),
                BrandUi.dp(this@GalleryActivity, 8), BrandUi.dp(this@GalleryActivity, 4))
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, values)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) = refresh()
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        category = spinner(categories)
        sort = spinner(sorts)

        val filterBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 12),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 8))
            addView(category, LinearLayout.LayoutParams(0, BrandUi.dp(this@GalleryActivity, 46), 1.3f))
            addView(BrandUi.hSpace(this@GalleryActivity, 10))
            addView(sort, LinearLayout.LayoutParams(0, BrandUi.dp(this@GalleryActivity, 46), 1f))
        }
        root.addView(filterBar)

        emptyView = TextView(this).apply {
            text = "جاري تحميل ملفاتك من تيليغرام..."
            textSize = 15f
            setTextColor(BrandUi.TEXT_MUTED)
            gravity = Gravity.CENTER
            setPadding(BrandUi.dp(this@GalleryActivity, 24), BrandUi.dp(this@GalleryActivity, 48),
                BrandUi.dp(this@GalleryActivity, 24), BrandUi.dp(this@GalleryActivity, 48))
        }
        root.addView(emptyView)

        grid = GridView(this).apply {
            horizontalSpacing = BrandUi.dp(this@GalleryActivity, 8)
            verticalSpacing = BrandUi.dp(this@GalleryActivity, 8)
            clipToPadding = false
            setPadding(BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 20))
            setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        Thread {
            try {
                val items = Library.list()
                runOnUiThread {
                    all = items
                    refresh()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    emptyView.visibility = View.VISIBLE
                    emptyView.text = e.message ?: "تعذّر جلب الملفات"
                    Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                }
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
        emptyView.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = "لا توجد ملفات في «$c» بعد.\nارفع ملفاتك من الصفحة الرئيسية أو عبر مشاركة."

        val isMedia = c == "الاستوديو" || c == "الصور" || c == "الفيديو"
        grid.numColumns = if (isMedia) 3 else 1
        grid.adapter = object : ArrayAdapter<Item>(this, 0, shown) {
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val item = shown[i]
                val card = LinearLayout(context).apply {
                    orientation = if (isMedia) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = BrandUi.roundedCard(context, BrandUi.SURFACE, 14, 0xFFE3EEF8.toInt(), 1)
                    elevation = BrandUi.dp(context, 1).toFloat()
                    val p = BrandUi.dp(context, 8)
                    setPadding(p, p, p, p)
                }
                val image = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageResource(R.drawable.brand_logo)
                    background = BrandUi.roundedCard(context, BrandUi.ICE, 10)
                    tag = item.id
                }
                item.thumb?.let { thumbnail(it, image) }
                if (isMedia) {
                    card.addView(image, LinearLayout.LayoutParams(-1, BrandUi.dp(context, 105)))
                    card.addView(BrandUi.vSpace(context, 6))
                } else {
                    card.addView(image, LinearLayout.LayoutParams(BrandUi.dp(context, 52), BrandUi.dp(context, 52)))
                    card.addView(BrandUi.hSpace(context, 12))
                }
                val metaCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                metaCol.addView(TextView(context).apply {
                    text = item.name
                    maxLines = if (isMedia) 1 else 2
                    textSize = if (isMedia) 11.5f else 14f
                    setTextColor(BrandUi.TEXT_DARK)
                    typeface = Typeface.DEFAULT_BOLD
                })
                metaCol.addView(TextView(context).apply {
                    text = "${DateFormat.format("yyyy-MM-dd", item.date)}  •  ${Formatter.formatFileSize(context, item.size)}"
                    maxLines = 1
                    textSize = if (isMedia) 10f else 12f
                    setTextColor(BrandUi.TEXT_MUTED)
                })
                card.addView(metaCol, if (isMedia) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))
                return card
            }
        }
    }

    private fun thumbnail(file: TdApi.File, view: ImageView) {
        Thread {
            runCatching {
                val done = Tg.call(TdApi.DownloadFile(file.id, 1, 0, 0, true)) as TdApi.File
                val bitmap = BitmapFactory.decodeFile(done.local.path)
                if (bitmap != null) runOnUiThread { view.setImageBitmap(bitmap) }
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
