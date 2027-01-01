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
    private val categories = Item.ALL_CATEGORIES
    private val sorts = listOf("الأحدث", "الأقدم", "الاسم", "الحجم", "النوع")
    private var selectedCategory = "الكل"
    private var all = listOf<Item>()
    private var shown = listOf<Item>()
    private lateinit var grid: GridView
    private lateinit var emptyView: TextView
    private lateinit var chipsBar: LinearLayout
    private lateinit var sort: Spinner
    private lateinit var countLabel: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BrandUi.NAVY
        window.navigationBarColor = BrandUi.BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(this@GalleryActivity)
            setBackgroundColor(BrandUi.BG)
        }

        // ====== ترويسة الاستوديو وملفاتي ======
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BrandUi.headerDrawable(this@GalleryActivity)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 16), BrandUi.dp(this@GalleryActivity, 22),
                BrandUi.dp(this@GalleryActivity, 16), BrandUi.dp(this@GalleryActivity, 18)
            )
        }
        val backBtn = TextView(this).apply {
            text = "→"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@GalleryActivity, 0x26FFFFFF, 12)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 6)
            )
            setOnClickListener { finish() }
        }
        header.addView(backBtn)
        header.addView(BrandUi.hSpace(this, 12))
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = I18n.t(this@GalleryActivity, "gallery_title")
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        countLabel = TextView(this).apply {
            text = "جاري التحميل..."
            textSize = 12f
            setTextColor(0xFFE3F2FF.toInt())
        }
        titleCol.addView(countLabel)
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)

        // ====== شريط التصنيفات الأفقي القابل للتمرير مع عدّاد لكل نوع ======
        val hScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 12),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 4)
            )
            clipToPadding = false
        }
        chipsBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hScroll.addView(chipsBar)
        root.addView(hScroll)

        // ====== شريط الترتيب ======
        sort = Spinner(this).apply {
            background = BrandUi.roundedCard(this@GalleryActivity, BrandUi.SURFACE, 12, BrandUi.ICE_BORDER, 1)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 4),
                BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 4)
            )
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, sorts)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) = refresh()
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        val sortBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 6)
            )
            addView(TextView(this@GalleryActivity).apply {
                text = I18n.t(this@GalleryActivity, "sort_by")
                textSize = 13f
                setTextColor(BrandUi.TEXT_MUTED)
            })
            addView(BrandUi.hSpace(this@GalleryActivity, 10))
            addView(sort, LinearLayout.LayoutParams(0, BrandUi.dp(this@GalleryActivity, 42), 1f))
        }
        root.addView(sortBar)

        emptyView = TextView(this).apply {
            text = "جاري تحميل ملفاتك من تيليغرام..."
            textSize = 15f
            setTextColor(BrandUi.TEXT_MUTED)
            gravity = Gravity.CENTER
            setPadding(
                BrandUi.dp(this@GalleryActivity, 24), BrandUi.dp(this@GalleryActivity, 48),
                BrandUi.dp(this@GalleryActivity, 24), BrandUi.dp(this@GalleryActivity, 48)
            )
        }
        root.addView(emptyView)

        grid = GridView(this).apply {
            horizontalSpacing = BrandUi.dp(this@GalleryActivity, 8)
            verticalSpacing = BrandUi.dp(this@GalleryActivity, 8)
            clipToPadding = false
            setPadding(
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 20)
            )
            setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        renderChips()
    }

    override fun onResume() {
        super.onResume()
        Thread {
            try {
                val items = Library.list()
                runOnUiThread {
                    all = items
                    renderChips()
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

    private fun countFor(cat: String): Int = when (cat) {
        "الكل" -> all.size
        "الاستوديو" -> all.count { it.category in listOf("الصور", "الفيديو") }
        else -> all.count { it.category == cat }
    }

    private fun renderChips() {
        if (!::chipsBar.isInitialized) return
        chipsBar.removeAllViews()
        for (cat in categories) {
            val active = cat == selectedCategory
            val c = countFor(cat)
            val chip = TextView(this).apply {
                text = if (all.isNotEmpty()) "$cat ($c)" else cat
                textSize = 13f
                typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (active) Color.WHITE else BrandUi.NAVY)
                background = if (active) {
                    BrandUi.gradientPill(this@GalleryActivity, BrandUi.NAVY, BrandUi.BLUE, 50)
                } else {
                    BrandUi.roundedCard(this@GalleryActivity, BrandUi.SURFACE, 50, BrandUi.ICE_BORDER, 1)
                }
                setPadding(
                    BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 8),
                    BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 8)
                )
                setOnClickListener {
                    selectedCategory = cat
                    renderChips()
                    refresh()
                }
            }
            chipsBar.addView(chip, LinearLayout.LayoutParams(-2, -2).apply {
                marginEnd = BrandUi.dp(this@GalleryActivity, 8)
            })
        }
    }

    private fun refresh() {
        if (!::grid.isInitialized || !::sort.isInitialized) return
        val list = all.filter {
            selectedCategory == "الكل" ||
                it.category == selectedCategory ||
                (selectedCategory == "الاستوديو" && it.category in listOf("الصور", "الفيديو"))
        }
        shown = when (sort.selectedItemPosition) {
            1 -> list.sortedBy { it.date }
            2 -> list.sortedBy { it.name.lowercase() }
            3 -> list.sortedByDescending { it.size }
            4 -> list.sortedWith(compareBy({ it.category }, { it.name.lowercase() }))
            else -> list.sortedByDescending { it.date }
        }
        countLabel.text = "$selectedCategory: ${shown.size} ملف"
        emptyView.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = "لا توجد ملفات في «$selectedCategory» بعد.\nارفع ملفاتك من الصفحة الرئيسية أو عبر مشاركة."

        val isMedia = selectedCategory in listOf("الاستوديو", "الصور", "الفيديو")
        grid.numColumns = if (isMedia) 3 else 1
        grid.adapter = object : ArrayAdapter<Item>(this, 0, shown) {
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val item = shown[i]
                val (bgCol, fgCol) = Item.badgeColorFor(item.category)
                val card = LinearLayout(context).apply {
                    orientation = if (isMedia) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = BrandUi.roundedCard(context, BrandUi.SURFACE, 14, 0xFFE3EEF8.toInt(), 1)
                    elevation = BrandUi.dp(context, 1).toFloat()
                    val p = BrandUi.dp(context, 8)
                    setPadding(p, p, p, p)
                }

                if (item.thumb != null || item.category in listOf("الصور", "الفيديو")) {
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
                } else {
                    val iconBadge = TextView(context).apply {
                        text = Item.iconFor(item.category)
                        textSize = 24f
                        gravity = Gravity.CENTER
                        background = BrandUi.roundedCard(context, bgCol, 12)
                    }
                    if (isMedia) {
                        card.addView(iconBadge, LinearLayout.LayoutParams(-1, BrandUi.dp(context, 105)))
                        card.addView(BrandUi.vSpace(context, 6))
                    } else {
                        card.addView(iconBadge, LinearLayout.LayoutParams(BrandUi.dp(context, 52), BrandUi.dp(context, 52)))
                        card.addView(BrandUi.hSpace(context, 12))
                    }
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
                    val extTag = if (item.ext.isNotEmpty()) item.ext.uppercase() else "ملف"
                    text = "${DateFormat.format("yyyy-MM-dd", item.date)}  •  ${Formatter.formatFileSize(context, item.size)}  •  $extTag"
                    maxLines = 1
                    textSize = if (isMedia) 9.5f else 11.5f
                    setTextColor(BrandUi.TEXT_MUTED)
                })
                card.addView(metaCol, if (isMedia) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))

                if (!isMedia) {
                    card.addView(BrandUi.hSpace(context, 6))
                    card.addView(BrandUi.statusBadge(context, item.category, bgCol, fgCol))
                }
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
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, item.mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }.onFailure {
            Toast.makeText(this, "لا يوجد تطبيق يفتح ملفات .${item.ext.ifEmpty { "هذا النوع" }}", Toast.LENGTH_LONG).show()
        }
    }
}
