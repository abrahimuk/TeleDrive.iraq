package app.teledrive

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.*
import java.io.File

class LocalFilesActivity : Activity() {
    private val storageRoot: File by lazy { Environment.getExternalStorageDirectory() }
    private var currentDir: File = Environment.getExternalStorageDirectory()
    private var entries = listOf<File>()
    private var selectMode = false
    private val selectedPaths = linkedSetOf<String>()

    private lateinit var listView: ListView
    private lateinit var pathLabel: TextView
    private lateinit var countLabel: TextView
    private lateinit var emptyView: TextView
    private lateinit var actionBar: LinearLayout
    private lateinit var selCountText: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BrandUi.NAVY
        window.navigationBarColor = BrandUi.BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(this@LocalFilesActivity)
            setBackgroundColor(BrandUi.BG)
        }

        // ====== الترويسة ======
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BrandUi.headerDrawable(this@LocalFilesActivity)
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 14), BrandUi.dp(this@LocalFilesActivity, 20),
                BrandUi.dp(this@LocalFilesActivity, 14), BrandUi.dp(this@LocalFilesActivity, 16)
            )
        }
        val backBtn = TextView(this).apply {
            text = "→"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@LocalFilesActivity, 0x26FFFFFF, 12)
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 6),
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 6)
            )
            setOnClickListener { navigateUpOrFinish() }
        }
        header.addView(backBtn)
        header.addView(BrandUi.hSpace(this, 10))
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "ملفات الجهاز"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        countLabel = TextView(this).apply {
            text = "مدير الملفات المحلي"
            textSize = 11.5f
            setTextColor(0xFFE3F2FF.toInt())
        }
        titleCol.addView(countLabel)
        header.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))

        val newFolderBtn = TextView(this).apply {
            text = "📁+"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@LocalFilesActivity, 0x2EFFFFFF, 12)
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 6),
                BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 6)
            )
            setOnClickListener { showCreateFolderDialog() }
        }
        header.addView(newFolderBtn)
        header.addView(BrandUi.hSpace(this, 6))

        val syncBtn = TextView(this).apply {
            text = "☁↻"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@LocalFilesActivity, 0x2EFFFFFF, 12)
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 6),
                BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 6)
            )
            setOnClickListener { triggerSync() }
        }
        header.addView(syncBtn)
        root.addView(header)

        // ====== شريط المسار والوصول السريع لمجلد teledrive ======
        val quickBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(BrandUi.ICE)
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 8),
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 8)
            )
        }
        pathLabel = TextView(this).apply {
            text = "📂 وحدة التخزين"
            textSize = 12.5f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        quickBar.addView(pathLabel, LinearLayout.LayoutParams(0, -2, 1f))
        val tdShortcut = TextView(this).apply {
            text = "مجلد teledrive"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = BrandUi.gradientPill(this@LocalFilesActivity, BrandUi.NAVY, BrandUi.BLUE, 50)
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 5),
                BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 5)
            )
            setOnClickListener {
                if (ensurePermission()) {
                    currentDir = LocalSyncWatcher.ensureTeledriveDir()
                    exitSelectMode()
                    loadDir()
                }
            }
        }
        quickBar.addView(tdShortcut)
        root.addView(quickBar)

        emptyView = TextView(this).apply {
            textSize = 14f
            setTextColor(BrandUi.TEXT_MUTED)
            gravity = Gravity.CENTER
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 24), BrandUi.dp(this@LocalFilesActivity, 40),
                BrandUi.dp(this@LocalFilesActivity, 24), BrandUi.dp(this@LocalFilesActivity, 40)
            )
            visibility = View.GONE
        }
        root.addView(emptyView)

        listView = ListView(this).apply {
            divider = null
            dividerHeight = BrandUi.dp(this@LocalFilesActivity, 6)
            clipToPadding = false
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 10),
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 12)
            )
            setOnItemClickListener { _, _, i, _ ->
                val f = entries[i]
                if (selectMode) {
                    toggleSelection(f)
                } else if (f.isDirectory) {
                    currentDir = f
                    loadDir()
                } else {
                    openLocalFile(f)
                }
            }
            setOnItemLongClickListener { _, _, i, _ ->
                showItemMenu(entries[i])
                true
            }
        }
        root.addView(listView, LinearLayout.LayoutParams(-1, 0, 1f))

        // ====== شريط إجراءات التحديد المتعدد ======
        actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = BrandUi.roundedCard(this@LocalFilesActivity, Color.WHITE, 0, BrandUi.ICE_BORDER, 1)
            elevation = BrandUi.dp(this@LocalFilesActivity, 8).toFloat()
            setPadding(
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 8),
                BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 10)
            )
            visibility = View.GONE
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        selCountText = TextView(this).apply {
            text = "تم تحديد 0"
            textSize = 13f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        }
        topRow.addView(selCountText, LinearLayout.LayoutParams(0, -2, 1f))
        topRow.addView(TextView(this).apply {
            text = "تحديد الكل"
            textSize = 12.5f
            setTextColor(BrandUi.BLUE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 4), BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 4))
            setOnClickListener {
                if (selectedPaths.size == entries.size) selectedPaths.clear()
                else selectedPaths.addAll(entries.map { it.absolutePath })
                updateSelectionUi()
            }
        })
        topRow.addView(TextView(this).apply {
            text = "إلغاء"
            textSize = 12.5f
            setTextColor(0xFFDC2626.toInt())
            typeface = Typeface.DEFAULT_BOLD
            setPadding(BrandUi.dp(this@LocalFilesActivity, 10), BrandUi.dp(this@LocalFilesActivity, 4), BrandUi.dp(this@LocalFilesActivity, 6), BrandUi.dp(this@LocalFilesActivity, 4))
            setOnClickListener { exitSelectMode() }
        })
        actionBar.addView(topRow)
        actionBar.addView(BrandUi.vSpace(this, 6))

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun actBtn(label: String, bg: Int, fg: Int, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(fg)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@LocalFilesActivity, bg, 10)
            setPadding(BrandUi.dp(this@LocalFilesActivity, 8), BrandUi.dp(this@LocalFilesActivity, 9), BrandUi.dp(this@LocalFilesActivity, 8), BrandUi.dp(this@LocalFilesActivity, 9))
            setOnClickListener { onClick() }
        }
        btnRow.addView(actBtn("نقل إلى...", BrandUi.ICE, BrandUi.NAVY) {
            val files = selectedFiles()
            if (files.isNotEmpty()) showMoveDialog(files)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        btnRow.addView(BrandUi.hSpace(this, 6))
        btnRow.addView(actBtn("رفع للسحابة", BrandUi.BLUE, Color.WHITE) {
            val files = selectedFiles()
            if (files.isNotEmpty()) uploadFilesNow(files)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        btnRow.addView(BrandUi.hSpace(this, 6))
        btnRow.addView(actBtn("حذف", 0xFFFEE2E2.toInt(), 0xFFB91C1C.toInt()) {
            val files = selectedFiles()
            if (files.isNotEmpty()) confirmDelete(files)
        }, LinearLayout.LayoutParams(0, -2, 0.7f))
        actionBar.addView(btnRow)
        root.addView(actionBar)

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (LocalSyncWatcher.hasStoragePermission(this)) {
            LocalSyncWatcher.ensureTeledriveDir()
            loadDir()
        } else {
            emptyView.visibility = View.VISIBLE
            emptyView.text = "لمنح Tele Drive صلاحية الوصول الكامل للملفات وإنشاء مجلد teledrive تلقائياً، اضغط الزر أدناه لتفعيل الصلاحية."
            entries = emptyList()
            listView.adapter = null
            askPermissionDialog()
        }
    }

    private fun ensurePermission(): Boolean {
        if (LocalSyncWatcher.hasStoragePermission(this)) return true
        askPermissionDialog()
        return false
    }

    private fun askPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("صلاحية الوصول إلى الملفات")
            .setMessage("لتصفح ملفات الجهاز وإنشاء مجلد teledrive الذي يرفع أي ملف يُنقل إليه تلقائياً، يرجى تفعيل «الوصول إلى كل الملفات».")
            .setPositiveButton("فتح الإعدادات") { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                .setData(Uri.parse("package:$packageName"))
                        )
                    }.onFailure {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    requestPermissions(
                        arrayOf(
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ),
                        20
                    )
                }
            }
            .setNegativeButton("لاحقاً", null)
            .show()
    }

    private fun loadDir() {
        val rel = runCatching { currentDir.relativeTo(storageRoot).path }.getOrDefault("")
        pathLabel.text = if (rel.isEmpty() || rel == ".") "📂 وحدة التخزين" else "📂 $rel"

        val list = currentDir.listFiles()?.toList().orEmpty()
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))

        entries = list
        countLabel.text = "${list.count { it.isDirectory }} مجلد  •  ${list.count { it.isFile }} ملف"
        emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = if (currentDir.absolutePath == LocalSyncWatcher.teledriveDir().absolutePath) {
            "مجلد teledrive فارغ.\nأي ملف أو مجلد تنقله هنا يُرفع للسحابة تلقائياً ثم يُحذف من ذاكرة الجهاز لتوفير المساحة (يُعرض عبر الإنترنت من الاستوديو)."
        } else {
            "هذا المجلد فارغ."
        }
        renderList()
    }

    private fun renderList() {
        listView.adapter = object : ArrayAdapter<File>(this, 0, entries) {
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val f = entries[i]
                val checked = f.absolutePath in selectedPaths
                val isTd = f.absolutePath == LocalSyncWatcher.teledriveDir().absolutePath
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = BrandUi.roundedCard(
                        context,
                        when {
                            checked -> 0xFFDBEAFE.toInt()
                            isTd -> 0xFFEAF5FF.toInt()
                            else -> BrandUi.SURFACE
                        },
                        14,
                        if (checked || isTd) BrandUi.BLUE else 0xFFE3EEF8.toInt(),
                        if (checked) 2 else 1
                    )
                    val p = BrandUi.dp(context, 10)
                    setPadding(p, p, p, p)
                }

                if (selectMode) {
                    val cb = CheckBox(context).apply {
                        isChecked = checked
                        isClickable = false
                        isFocusable = false
                    }
                    card.addView(cb)
                    card.addView(BrandUi.hSpace(context, 4))
                }

                val icon = TextView(context).apply {
                    text = when {
                        isTd -> "☁"
                        f.isDirectory -> "📁"
                        else -> {
                            val ext = f.extension.lowercase()
                            Item.iconFor(Item.classify(ext, mimeOf(f)))
                        }
                    }
                    textSize = 23f
                    gravity = Gravity.CENTER
                    background = BrandUi.roundedCard(context, if (f.isDirectory) 0xFFEAF5FF.toInt() else 0xFFF4F9FF.toInt(), 11)
                }
                card.addView(icon, LinearLayout.LayoutParams(BrandUi.dp(context, 46), BrandUi.dp(context, 46)))
                card.addView(BrandUi.hSpace(context, 12))

                val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(context).apply {
                    text = if (isTd) "teledrive (مزامنة تلقائية)" else f.name
                    textSize = 14f
                    maxLines = 1
                    setTextColor(if (isTd) BrandUi.BLUE else BrandUi.TEXT_DARK)
                    typeface = Typeface.DEFAULT_BOLD
                })
                col.addView(TextView(context).apply {
                    text = if (f.isDirectory) {
                        val c = f.listFiles()?.count { !it.name.startsWith(".") } ?: 0
                        "$c عنصر  •  ${DateFormat.format("yyyy-MM-dd", f.lastModified())}"
                    } else {
                        "${Formatter.formatFileSize(context, f.length())}  •  ${DateFormat.format("yyyy-MM-dd HH:mm", f.lastModified())}"
                    }
                    textSize = 11.5f
                    setTextColor(BrandUi.TEXT_MUTED)
                })
                card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                return card
            }
        }
    }

    private fun toggleSelection(f: File) {
        if (!selectedPaths.add(f.absolutePath)) selectedPaths.remove(f.absolutePath)
        updateSelectionUi()
    }

    private fun selectedFiles(): List<File> =
        selectedPaths.map { File(it) }.filter { it.exists() }

    private fun enterSelectMode(first: File) {
        selectMode = true
        selectedPaths.clear()
        selectedPaths.add(first.absolutePath)
        actionBar.visibility = View.VISIBLE
        updateSelectionUi()
    }

    private fun exitSelectMode() {
        selectMode = false
        selectedPaths.clear()
        actionBar.visibility = View.GONE
        renderList()
    }

    private fun updateSelectionUi() {
        selCountText.text = "تم تحديد ${selectedPaths.size} عنصر"
        renderList()
    }

    private fun showItemMenu(f: File) {
        val options = arrayOf(
            "☑  تحديد متعدد (تحديد مجموعة كبيرة)",
            "📦  نقل إلى مجلد... (أو teledrive للرفع)",
            "☁  رفع إلى Tele Drive الآن",
            "✏  إعادة تسمية",
            "ℹ  معلومات الملف ومساره",
            "🗑  حذف"
        )
        AlertDialog.Builder(this)
            .setTitle(f.name)
            .setItems(options) { _, idx ->
                when (idx) {
                    0 -> enterSelectMode(f)
                    1 -> showMoveDialog(listOf(f))
                    2 -> uploadFilesNow(listOf(f))
                    3 -> showRenameDialog(f)
                    4 -> showInfoDialog(f)
                    5 -> confirmDelete(listOf(f))
                }
            }
            .show()
    }

    private fun showMoveDialog(files: List<File>) {
        val td = LocalSyncWatcher.ensureTeledriveDir()
        val choices = mutableListOf(td)
        val labels = mutableListOf("☁  مجلد teledrive (رفع وحذف من الجهاز)")

        val subDirs = currentDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() }.orEmpty()
        for (d in subDirs) {
            if (d.absolutePath != td.absolutePath) {
                choices.add(d)
                labels.add("📁  ${d.name}")
            }
        }
        val rootDirs = storageRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") && it.absolutePath != td.absolutePath }?.sortedBy { it.name.lowercase() }.orEmpty()
        for (d in rootDirs) {
            if (choices.none { it.absolutePath == d.absolutePath }) {
                choices.add(d)
                labels.add("📂  ${d.name}")
            }
        }

        AlertDialog.Builder(this)
            .setTitle("نقل ${files.size} عنصر إلى:")
            .setItems(labels.toTypedArray()) { _, idx ->
                val destDir = choices[idx]
                var moved = 0
                for (src in files) {
                    if (src.absolutePath == destDir.absolutePath) continue
                    val target = File(destDir, src.name)
                    if (src.renameTo(target)) moved++
                    else runCatching {
                        src.copyRecursively(target, overwrite = true)
                        src.deleteRecursively()
                        moved++
                    }
                }
                Toast.makeText(this, "تم نقل $moved عنصر", Toast.LENGTH_SHORT).show()
                exitSelectMode()
                loadDir()
                if (destDir.absolutePath == td.absolutePath && moved > 0) {
                    triggerSync()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showCreateFolderDialog() {
        if (!ensurePermission()) return
        val input = EditText(this).apply {
            hint = "اسم المجلد الجديد..."
            background = BrandUi.roundedCard(this@LocalFilesActivity, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(this@LocalFilesActivity, 14), BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 14), BrandUi.dp(this@LocalFilesActivity, 12))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrandUi.dp(this@LocalFilesActivity, 18), BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 18), BrandUi.dp(this@LocalFilesActivity, 4))
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("📁 إنشاء مجلد جديد")
            .setView(box)
            .setPositiveButton("إنشاء") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val ok = File(currentDir, name).mkdirs()
                    Toast.makeText(this, if (ok) "تم إنشاء المجلد" else "تعذّر الإنشاء", Toast.LENGTH_SHORT).show()
                    loadDir()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showRenameDialog(f: File) {
        val input = EditText(this).apply {
            setText(f.name)
            background = BrandUi.roundedCard(this@LocalFilesActivity, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(this@LocalFilesActivity, 14), BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 14), BrandUi.dp(this@LocalFilesActivity, 12))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrandUi.dp(this@LocalFilesActivity, 18), BrandUi.dp(this@LocalFilesActivity, 12), BrandUi.dp(this@LocalFilesActivity, 18), BrandUi.dp(this@LocalFilesActivity, 4))
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle("إعادة التسمية")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val ok = f.renameTo(File(f.parentFile, newName))
                    Toast.makeText(this, if (ok) "تم تغيير الاسم" else "تعذّر تغيير الاسم", Toast.LENGTH_SHORT).show()
                    loadDir()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showInfoDialog(f: File) {
        val typeStr = if (f.isDirectory) "مجلد" else "${mimeOf(f)}"
        val sizeStr = if (f.isDirectory) {
            val count = f.walkTopDown().count { it.isFile }
            "$count ملف داخل المجلد"
        } else {
            Formatter.formatFileSize(this, f.length())
        }
        val msg = "الاسم: ${f.name}\n\n" +
            "المسار الكامل:\n${f.absolutePath}\n\n" +
            "النوع: $typeStr\n" +
            "الحجم: $sizeStr\n" +
            "آخر تعديل: ${DateFormat.format("yyyy-MM-dd HH:mm:ss", f.lastModified())}"
        AlertDialog.Builder(this)
            .setTitle("ℹ معلومات الملف")
            .setMessage(msg)
            .setPositiveButton("حسناً", null)
            .show()
    }

    private fun confirmDelete(files: List<File>) {
        AlertDialog.Builder(this)
            .setTitle("حذف ${files.size} عنصر؟")
            .setMessage("سيتم حذف العناصر المحددة من ذاكرة الجهاز نهائياً.")
            .setPositiveButton("حذف") { _, _ ->
                var deleted = 0
                for (f in files) {
                    if (if (f.isDirectory) f.deleteRecursively() else f.delete()) deleted++
                }
                Toast.makeText(this, "تم حذف $deleted عنصر", Toast.LENGTH_SHORT).show()
                exitSelectMode()
                loadDir()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun uploadFilesNow(files: List<File>) {
        val pd = ProgressDialog.show(this, "Tele Drive", "جاري رفع ${files.size} عنصر للسحابة...", true, false)
        LocalSyncWatcher.uploadFiles(this, files) { uploaded, err ->
            pd.dismiss()
            if (err != null) {
                Toast.makeText(this, "تم رفع $uploaded • خطأ: $err", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "اكتمل رفع $uploaded ملف بنجاح ☁", Toast.LENGTH_SHORT).show()
            }
            exitSelectMode()
        }
    }

    private fun triggerSync() {
        val pd = ProgressDialog.show(this, "مزامنة teledrive", "جاري فحص ورفع الملفات الجديدة...", true, false)
        LocalSyncWatcher.syncNow(this) { uploaded, skipped, err ->
            pd.dismiss()
            when {
                err != null -> Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                uploaded > 0 -> Toast.makeText(this, "تم رفع $uploaded ملف جديد من مجلد teledrive", Toast.LENGTH_SHORT).show()
                else -> Toast.makeText(this, "كل الملفات ($skipped) مرفوعة ومحدّثة", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun mimeOf(f: File): String {
        val ext = f.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun openLocalFile(f: File) {
        runCatching {
            val uri = Uri.fromFile(f)
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mimeOf(f))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }.onFailure {
            Toast.makeText(this, "المسار: ${f.absolutePath}", Toast.LENGTH_LONG).show()
        }
    }

    private fun navigateUpOrFinish() {
        if (selectMode) {
            exitSelectMode()
            return
        }
        val parent = currentDir.parentFile
        if (currentDir.absolutePath != storageRoot.absolutePath && parent != null && parent.canRead()) {
            currentDir = parent
            loadDir()
        } else {
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        navigateUpOrFinish()
    }
}
