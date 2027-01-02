package app.teledrive

import android.app.Activity
import android.app.AlertDialog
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
    private var currentFolderId = ""
    private var all = listOf<Item>()
    private var shownEntries = listOf<Entry>()

    // وضع التحديد المتعدد للملفات السحابية
    private var selectMode = false
    private val selectedFileIds = linkedSetOf<String>()

    private lateinit var grid: GridView
    private lateinit var emptyView: TextView
    private lateinit var chipsBar: LinearLayout
    private lateinit var sort: Spinner
    private lateinit var countLabel: TextView
    private lateinit var pathLabel: TextView
    private lateinit var selectBar: LinearLayout
    private lateinit var selCountText: TextView

    private sealed class Entry {
        data class FolderEntry(val folder: Folder) : Entry()
        data class FileEntry(val item: Item) : Entry()
    }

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
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 20),
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 16)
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
            setOnClickListener { navigateUpOrFinish() }
        }
        header.addView(backBtn)
        header.addView(BrandUi.hSpace(this, 10))
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = I18n.t(this@GalleryActivity, "gallery_title")
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        countLabel = TextView(this).apply {
            text = "جاري التحميل..."
            textSize = 11.5f
            setTextColor(0xFFE3F2FF.toInt())
        }
        titleCol.addView(countLabel)
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))

        // زر إنشاء مجلد جديد
        val newFolderBtn = TextView(this).apply {
            text = "📁+"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@GalleryActivity, 0x2EFFFFFF, 12)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 6)
            )
            setOnClickListener { showCreateFolderDialog(currentFolderId) }
        }
        header.addView(newFolderBtn)
        header.addView(BrandUi.hSpace(this, 6))

        // زر الذكاء الاصطناعي Gemini
        val aiBtn = TextView(this).apply {
            text = "✨"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@GalleryActivity, 0x2EFFFFFF, 12)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 6),
                BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 6)
            )
            setOnClickListener {
                AiDialogs.showHub(this@GalleryActivity, { all }) {
                    renderChips()
                    refresh()
                }
            }
        }
        header.addView(aiBtn)
        root.addView(header)

        // ====== شريط مسار المجلدات (Breadcrumb) ======
        val pathBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(BrandUi.ICE)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 8),
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 8)
            )
        }
        pathLabel = TextView(this).apply {
            text = "📂 الرئيسية"
            textSize = 13f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                if (currentFolderId.isNotEmpty()) {
                    currentFolderId = ""
                    refresh()
                }
            }
        }
        pathBar.addView(pathLabel, LinearLayout.LayoutParams(0, -2, 1f))
        val addSubBtn = TextView(this).apply {
            text = "+ مجلد هنا"
            textSize = 12f
            setTextColor(BrandUi.BLUE)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { showCreateFolderDialog(currentFolderId) }
        }
        pathBar.addView(addSubBtn)
        root.addView(pathBar)

        // ====== شريط التصنيفات الأفقي القابل للتمرير مع عدّاد لكل نوع ======
        val hScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 10),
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
            textSize = 14.5f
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
            setOnItemClickListener { _, _, i, _ ->
                when (val entry = shownEntries[i]) {
                    is Entry.FolderEntry -> {
                        if (!selectMode) {
                            currentFolderId = entry.folder.id
                            refresh()
                        }
                    }
                    is Entry.FileEntry -> {
                        if (selectMode) {
                            toggleFileSelection(entry.item)
                        } else {
                            open(entry.item)
                        }
                    }
                }
            }
            setOnItemLongClickListener { _, _, i, _ ->
                when (val entry = shownEntries[i]) {
                    is Entry.FolderEntry -> showFolderMenu(entry.folder)
                    is Entry.FileEntry -> showFileMenu(entry.item)
                }
                true
            }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))

        // ====== شريط إجراءات التحديد المتعدد ======
        selectBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = BrandUi.roundedCard(this@GalleryActivity, Color.WHITE, 0, BrandUi.ICE_BORDER, 1)
            elevation = BrandUi.dp(this@GalleryActivity, 8).toFloat()
            setPadding(
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 8),
                BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 10)
            )
            visibility = View.GONE
        }
        val selTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        selCountText = TextView(this).apply {
            text = "تم تحديد 0 ملف"
            textSize = 13f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        }
        selTop.addView(selCountText, LinearLayout.LayoutParams(0, -2, 1f))
        selTop.addView(TextView(this).apply {
            text = "تحديد الكل"
            textSize = 12.5f
            setTextColor(BrandUi.BLUE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 4), BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 4))
            setOnClickListener {
                val visibleFiles = shownEntries.filterIsInstance<Entry.FileEntry>().map { it.item.id }
                if (selectedFileIds.size == visibleFiles.size) selectedFileIds.clear()
                else selectedFileIds.addAll(visibleFiles)
                updateSelectionUi()
            }
        })
        selTop.addView(TextView(this).apply {
            text = "إلغاء"
            textSize = 12.5f
            setTextColor(0xFFDC2626.toInt())
            typeface = Typeface.DEFAULT_BOLD
            setPadding(BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 4), BrandUi.dp(this@GalleryActivity, 6), BrandUi.dp(this@GalleryActivity, 4))
            setOnClickListener { exitSelectMode() }
        })
        selectBar.addView(selTop)
        selectBar.addView(BrandUi.vSpace(this, 6))
        selectBar.addView(TextView(this).apply {
            text = "📦  نقل الملفات المحددة إلى مجلد..."
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = BrandUi.gradientPill(this@GalleryActivity, BrandUi.NAVY, BrandUi.BLUE, 12)
            setPadding(BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 10), BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 10))
            setOnClickListener {
                val items = all.filter { it.id in selectedFileIds }
                if (items.isNotEmpty()) showMoveFilesDialog(items)
            }
        }, LinearLayout.LayoutParams(-1, -2))
        root.addView(selectBar)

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

    private fun enterSelectMode(first: Item) {
        selectMode = true
        selectedFileIds.clear()
        selectedFileIds.add(first.id)
        selectBar.visibility = View.VISIBLE
        updateSelectionUi()
    }

    private fun exitSelectMode() {
        selectMode = false
        selectedFileIds.clear()
        selectBar.visibility = View.GONE
        refresh()
    }

    private fun toggleFileSelection(item: Item) {
        if (!selectedFileIds.add(item.id)) selectedFileIds.remove(item.id)
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        selCountText.text = "تم تحديد ${selectedFileIds.size} ملف"
        refresh()
    }

    private fun navigateUpOrFinish() {
        if (selectMode) {
            exitSelectMode()
            return
        }
        if (currentFolderId.isNotEmpty()) {
            val cur = FolderStore.getFolder(this, currentFolderId)
            currentFolderId = cur?.parentId ?: ""
            refresh()
        } else {
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        navigateUpOrFinish()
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
        pathLabel.text = "📂 " + FolderStore.pathString(this, currentFolderId)

        val folderMode = selectedCategory == "الكل"
        val childFolders = if (folderMode) {
            FolderStore.listChildren(this, currentFolderId).map { Entry.FolderEntry(it) }
        } else emptyList()

        val filteredFiles = all.filter { item ->
            val catOk = selectedCategory == "الكل" ||
                item.category == selectedCategory ||
                (selectedCategory == "الاستوديو" && item.category in listOf("الصور", "الفيديو"))
            val folderOk = !folderMode || FolderStore.folderOf(this, item.id) == currentFolderId
            catOk && folderOk
        }

        val sortedFiles = when (sort.selectedItemPosition) {
            1 -> filteredFiles.sortedBy { it.date }
            2 -> filteredFiles.sortedBy { FolderStore.displayNameOf(this, it).lowercase() }
            3 -> filteredFiles.sortedByDescending { it.size }
            4 -> filteredFiles.sortedWith(compareBy({ it.category }, { FolderStore.displayNameOf(this, it).lowercase() }))
            else -> filteredFiles.sortedByDescending { it.date }
        }.map { Entry.FileEntry(it) }

        shownEntries = childFolders + sortedFiles
        countLabel.text = if (folderMode) {
            "${childFolders.size} مجلد  •  ${sortedFiles.size} ملف"
        } else {
            "$selectedCategory: ${sortedFiles.size} ملف"
        }

        emptyView.visibility = if (shownEntries.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = if (currentFolderId.isNotEmpty() && folderMode) {
            "هذا المجلد فارغ.\nاضغط مطوّلاً على أي ملف واختر (تحديد متعدد) أو (نقل إلى مجلد)، أو أنشئ مجلداً فرعياً بالضغط على (+ مجلد هنا)."
        } else {
            "لا توجد ملفات في «$selectedCategory» بعد.\nارفع ملفاتك من الصفحة الرئيسية أو من مدير الملفات المحلي."
        }

        val isMedia = selectedCategory in listOf("الاستوديو", "الصور", "الفيديو")
        grid.numColumns = if (isMedia) 3 else 1
        grid.adapter = object : ArrayAdapter<Entry>(this, 0, shownEntries) {
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                return when (val entry = shownEntries[i]) {
                    is Entry.FolderEntry -> renderFolderCard(entry.folder)
                    is Entry.FileEntry -> renderFileCard(entry.item, isMedia)
                }
            }
        }
    }

    private fun renderFolderCard(folder: Folder): View {
        val subCount = FolderStore.countSubfoldersIn(this, folder.id)
        val fileCount = FolderStore.countFilesIn(this, folder.id, all)
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BrandUi.roundedCard(this@GalleryActivity, 0xFFEAF5FF.toInt(), 14, BrandUi.ICE_BORDER, 1)
            val p = BrandUi.dp(this@GalleryActivity, 10)
            setPadding(p, p, p, p)

            addView(TextView(this@GalleryActivity).apply {
                text = "📁"
                textSize = 26f
                gravity = Gravity.CENTER
                background = BrandUi.roundedCard(this@GalleryActivity, Color.WHITE, 12)
            }, LinearLayout.LayoutParams(BrandUi.dp(this@GalleryActivity, 50), BrandUi.dp(this@GalleryActivity, 50)))
            addView(BrandUi.hSpace(this@GalleryActivity, 12))

            val col = LinearLayout(this@GalleryActivity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this@GalleryActivity).apply {
                text = folder.name
                textSize = 15f
                setTextColor(BrandUi.NAVY)
                typeface = Typeface.DEFAULT_BOLD
            })
            col.addView(TextView(this@GalleryActivity).apply {
                text = "$subCount مجلد فرعي  •  $fileCount ملف"
                textSize = 11.5f
                setTextColor(BrandUi.TEXT_MUTED)
            })
            addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(this@GalleryActivity).apply {
                text = "‹"
                textSize = 22f
                setTextColor(BrandUi.BLUE)
                typeface = Typeface.DEFAULT_BOLD
            })
        }
    }

    private fun renderFileCard(item: Item, isMedia: Boolean): View {
        val checked = item.id in selectedFileIds
        val displayName = FolderStore.displayNameOf(this, item)
        val (bgCol, fgCol) = Item.badgeColorFor(item.category)
        val card = LinearLayout(this).apply {
            orientation = if (isMedia) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BrandUi.roundedCard(
                this@GalleryActivity,
                if (checked) 0xFFDBEAFE.toInt() else BrandUi.SURFACE,
                14,
                if (checked) BrandUi.BLUE else 0xFFE3EEF8.toInt(),
                if (checked) 2 else 1
            )
            elevation = BrandUi.dp(this@GalleryActivity, 1).toFloat()
            val p = BrandUi.dp(this@GalleryActivity, 8)
            setPadding(p, p, p, p)
        }

        if (selectMode && !isMedia) {
            card.addView(CheckBox(this).apply {
                isChecked = checked
                isClickable = false
                isFocusable = false
            })
            card.addView(BrandUi.hSpace(this, 4))
        }

        if (item.thumb != null || item.category in listOf("الصور", "الفيديو")) {
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(R.drawable.brand_logo)
                background = BrandUi.roundedCard(this@GalleryActivity, BrandUi.ICE, 10)
                tag = item.id
            }
            item.thumb?.let { thumbnail(it, image) }
            if (isMedia) {
                card.addView(image, LinearLayout.LayoutParams(-1, BrandUi.dp(this, 105)))
                card.addView(BrandUi.vSpace(this, 6))
            } else {
                card.addView(image, LinearLayout.LayoutParams(BrandUi.dp(this, 52), BrandUi.dp(this, 52)))
                card.addView(BrandUi.hSpace(this, 12))
            }
        } else {
            val iconBadge = TextView(this).apply {
                text = Item.iconFor(item.category)
                textSize = 24f
                gravity = Gravity.CENTER
                background = BrandUi.roundedCard(this@GalleryActivity, bgCol, 12)
            }
            if (isMedia) {
                card.addView(iconBadge, LinearLayout.LayoutParams(-1, BrandUi.dp(this, 105)))
                card.addView(BrandUi.vSpace(this, 6))
            } else {
                card.addView(iconBadge, LinearLayout.LayoutParams(BrandUi.dp(this, 52), BrandUi.dp(this, 52)))
                card.addView(BrandUi.hSpace(this, 12))
            }
        }

        val metaCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        metaCol.addView(TextView(this).apply {
            text = if (selectMode && isMedia && checked) "✓ $displayName" else displayName
            maxLines = if (isMedia) 1 else 2
            textSize = if (isMedia) 11.5f else 14f
            setTextColor(BrandUi.TEXT_DARK)
            typeface = Typeface.DEFAULT_BOLD
        })
        metaCol.addView(TextView(this).apply {
            val extTag = if (item.ext.isNotEmpty()) item.ext.uppercase() else "ملف"
            text = "${DateFormat.format("yyyy-MM-dd", item.date)}  •  ${Formatter.formatFileSize(this@GalleryActivity, item.size)}  •  $extTag"
            maxLines = 1
            textSize = if (isMedia) 9.5f else 11.5f
            setTextColor(BrandUi.TEXT_MUTED)
        })
        card.addView(metaCol, if (isMedia) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))

        if (!isMedia) {
            card.addView(BrandUi.hSpace(this, 6))
            card.addView(BrandUi.statusBadge(this, item.category, bgCol, fgCol))
        }
        return card
    }

    private fun showCreateFolderDialog(parentId: String) {
        val input = EditText(this).apply {
            hint = "اسم المجلد..."
            background = BrandUi.roundedCard(this@GalleryActivity, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 12),
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 12)
            )
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(this@GalleryActivity)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 18), BrandUi.dp(this@GalleryActivity, 12),
                BrandUi.dp(this@GalleryActivity, 18), BrandUi.dp(this@GalleryActivity, 4)
            )
            addView(TextView(this@GalleryActivity).apply {
                text = "سيتم إنشاء المجلد داخل: ${FolderStore.pathString(this@GalleryActivity, parentId)}"
                textSize = 12.5f
                setTextColor(BrandUi.TEXT_MUTED)
            })
            addView(BrandUi.vSpace(this@GalleryActivity, 8))
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("📁 إنشاء مجلد جديد")
            .setView(box)
            .setPositiveButton("إنشاء") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    FolderStore.create(this, name, parentId)
                    refresh()
                    Toast.makeText(this, "تم إنشاء مجلد «$name»", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showFolderMenu(folder: Folder) {
        val options = arrayOf(
            "فتح المجلد",
            "إنشاء مجلد فرعي داخله",
            "إعادة تسمية المجلد",
            "ℹ معلومات المجلد ومساره",
            "حذف المجلد (تبقى الملفات محفوظة)"
        )
        AlertDialog.Builder(this)
            .setTitle("📁 ${folder.name}")
            .setItems(options) { _, idx ->
                when (idx) {
                    0 -> {
                        currentFolderId = folder.id
                        refresh()
                    }
                    1 -> showCreateFolderDialog(folder.id)
                    2 -> showRenameFolderDialog(folder)
                    3 -> {
                        val msg = "الاسم: ${folder.name}\n\n" +
                            "المسار السحابي:\n${FolderStore.pathString(this, folder.id)}\n\n" +
                            "المجلدات الفرعية: ${FolderStore.countSubfoldersIn(this, folder.id)}\n" +
                            "الملفات المباشرة: ${FolderStore.countFilesIn(this, folder.id, all)}"
                        AlertDialog.Builder(this)
                            .setTitle("ℹ معلومات المجلد")
                            .setMessage(msg)
                            .setPositiveButton("حسناً", null)
                            .show()
                    }
                    4 -> AlertDialog.Builder(this)
                        .setTitle("حذف «${folder.name}»؟")
                        .setMessage("سيُحذف المجلد والمجلدات الفرعية فقط، وستبقى ملفاتك محفوظة بأمان.")
                        .setPositiveButton("حذف") { _, _ ->
                            FolderStore.delete(this, folder.id)
                            refresh()
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }
            }
            .show()
    }

    private fun showRenameFolderDialog(folder: Folder) {
        val input = EditText(this).apply {
            setText(folder.name)
            background = BrandUi.roundedCard(this@GalleryActivity, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 12),
                BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 12)
            )
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                BrandUi.dp(this@GalleryActivity, 18), BrandUi.dp(this@GalleryActivity, 12),
                BrandUi.dp(this@GalleryActivity, 18), BrandUi.dp(this@GalleryActivity, 4)
            )
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("إعادة تسمية المجلد")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                FolderStore.rename(this, folder.id, input.text.toString())
                refresh()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showFileMenu(item: Item) {
        val displayName = FolderStore.displayNameOf(this, item)
        val options = arrayOf(
            "☑  تحديد متعدد (نقل مجموعة ملفات)",
            "📦  نقل إلى مجلد...",
            "✏  إعادة تسمية",
            "ℹ  معلومات الملف ومساره",
            "✨  قراءة وتلخيص بـ Gemini",
            "💬  سؤال Gemini عن هذا الملف",
            "فتح الملف"
        )
        AlertDialog.Builder(this)
            .setTitle(displayName)
            .setItems(options) { _, idx ->
                when (idx) {
                    0 -> enterSelectMode(item)
                    1 -> showMoveFilesDialog(listOf(item))
                    2 -> showRenameFileDialog(item)
                    3 -> showFileInfoDialog(item)
                    4 -> AiDialogs.showAskFileDialog(this, item, "اقرأ هذا الملف ولخّص أهم ما فيه بنقاط واضحة.")
                    5 -> AiDialogs.showAskFileDialog(this, item)
                    6 -> open(item)
                }
            }
            .show()
    }

    private fun showRenameFileDialog(item: Item) {
        val input = EditText(this).apply {
            setText(FolderStore.displayNameOf(this@GalleryActivity, item))
            background = BrandUi.roundedCard(this@GalleryActivity, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 14), BrandUi.dp(this@GalleryActivity, 12))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrandUi.dp(this@GalleryActivity, 18), BrandUi.dp(this@GalleryActivity, 12), BrandUi.dp(this@GalleryActivity, 18), BrandUi.dp(this@GalleryActivity, 4))
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("إعادة تسمية الملف")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                FolderStore.renameFileDisplay(this, item.id, input.text.toString())
                refresh()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showFileInfoDialog(item: Item) {
        val folderPath = FolderStore.pathString(this, FolderStore.folderOf(this, item.id))
        val msg = "الاسم المعروض: ${FolderStore.displayNameOf(this, item)}\n" +
            "الاسم الأصلي: ${item.name}\n\n" +
            "المسار داخل Tele Drive:\n$folderPath\n\n" +
            "التصنيف: ${item.category}\n" +
            "النوع (MIME): ${item.mime}\n" +
            "الحجم: ${Formatter.formatFileSize(this, item.size)}\n" +
            "عدد الأجزاء في تيليغرام: ${item.parts.size}\n" +
            "تاريخ الرفع: ${DateFormat.format("yyyy-MM-dd HH:mm:ss", item.date)}"
        AlertDialog.Builder(this)
            .setTitle("ℹ معلومات الملف")
            .setMessage(msg)
            .setPositiveButton("حسناً", null)
            .show()
    }

    private fun showMoveFilesDialog(items: List<Item>) {
        val folders = FolderStore.listAll(this)
        val labels = mutableListOf("📂 الرئيسية", "➕ إنشاء مجلد جديد هنا...")
        val ids = mutableListOf("", "__NEW__")
        for (f in folders) {
            labels.add("📁 " + FolderStore.pathString(this, f.id))
            ids.add(f.id)
        }
        AlertDialog.Builder(this)
            .setTitle("نقل ${items.size} ملف إلى:")
            .setItems(labels.toTypedArray()) { _, idx ->
                val target = ids[idx]
                if (target == "__NEW__") {
                    showCreateFolderDialog(currentFolderId)
                } else {
                    for (it in items) FolderStore.moveFile(this, it.id, target)
                    Toast.makeText(this, "تم نقل ${items.size} ملف بنجاح", Toast.LENGTH_SHORT).show()
                    exitSelectMode()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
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
