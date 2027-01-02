package app.teledrive

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.*

object AiDialogs {
    fun showHub(act: Activity, allItemsProvider: () -> List<Item>, onOrganized: () -> Unit = {}) {
        val hasKey = GeminiAi.hasKey(act)
        val options = arrayOf(
            if (hasKey) "🔑  تغيير مفتاح Gemini API" else "🔑  إضافة مفتاح Gemini API (مطلوب)",
            "🗂  تصنيف الملفات تلقائياً داخل مجلدات",
            "💬  اسأل الذكاء الاصطناعي عن ملفاتك",
            "🌐  الحصول على مفتاح Gemini مجاني"
        )
        AlertDialog.Builder(act)
            .setTitle("✨ الذكاء الاصطناعي (Gemini)")
            .setItems(options) { _, idx ->
                when (idx) {
                    0 -> showKeyDialog(act)
                    1 -> {
                        if (!ensureKey(act)) return@setItems
                        runAutoClassify(act, allItemsProvider(), onOrganized)
                    }
                    2 -> {
                        if (!ensureKey(act)) return@setItems
                        showAskLibraryDialog(act, allItemsProvider())
                    }
                    3 -> runCatching {
                        act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey")))
                    }
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    fun ensureKey(act: Activity): Boolean {
        if (GeminiAi.hasKey(act)) return true
        showKeyDialog(act)
        return false
    }

    fun showKeyDialog(act: Activity, onSaved: () -> Unit = {}) {
        val keyInput = EditText(act).apply {
            hint = "AIzaSy..."
            setText(GeminiAi.getApiKey(act))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            textDirection = View.TEXT_DIRECTION_LTR
            background = BrandUi.roundedCard(act, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(act, 14), BrandUi.dp(act, 12), BrandUi.dp(act, 14), BrandUi.dp(act, 12))
        }
        val modelInput = EditText(act).apply {
            hint = GeminiAi.DEFAULT_MODEL
            setText(GeminiAi.getModel(act))
            textDirection = View.TEXT_DIRECTION_LTR
            background = BrandUi.roundedCard(act, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(act, 14), BrandUi.dp(act, 10), BrandUi.dp(act, 14), BrandUi.dp(act, 10))
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(act)
            setPadding(BrandUi.dp(act, 18), BrandUi.dp(act, 12), BrandUi.dp(act, 18), BrandUi.dp(act, 4))
            addView(TextView(act).apply {
                text = "أدخل مفتاح Gemini API الخاص بك ليعمل تصنيف الملفات وقراءتها والسؤال عنها (يُحفظ على جهازك فقط):"
                textSize = 13f
                setTextColor(BrandUi.TEXT_MUTED)
            })
            addView(BrandUi.vSpace(act, 10))
            addView(keyInput, LinearLayout.LayoutParams(-1, -2))
            addView(BrandUi.vSpace(act, 10))
            addView(TextView(act).apply {
                text = "النموذج (Model):"
                textSize = 12f
                setTextColor(BrandUi.TEXT_MUTED)
            })
            addView(BrandUi.vSpace(act, 4))
            addView(modelInput, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(act)
            .setTitle("🔑 مفتاح Gemini API")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                GeminiAi.setApiKey(act, keyInput.text.toString())
                GeminiAi.setModel(act, modelInput.text.toString())
                Toast.makeText(act, if (GeminiAi.hasKey(act)) "تم حفظ مفتاح Gemini بنجاح" else "تم مسح المفتاح", Toast.LENGTH_SHORT).show()
                onSaved()
            }
            .setNeutralButton("جلب مفتاح مجاني") { _, _ ->
                runCatching {
                    act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey")))
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showAskFileDialog(act: Activity, item: Item, presetQuestion: String = "") {
        if (!ensureKey(act)) return
        val qInput = EditText(act).apply {
            hint = "اكتب سؤالك عن الملف..."
            setText(presetQuestion)
            background = BrandUi.roundedCard(act, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(act, 14), BrandUi.dp(act, 12), BrandUi.dp(act, 14), BrandUi.dp(act, 12))
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(act)
            setPadding(BrandUi.dp(act, 18), BrandUi.dp(act, 12), BrandUi.dp(act, 18), BrandUi.dp(act, 4))
            addView(TextView(act).apply {
                text = "الملف: ${item.name}"
                textSize = 13f
                setTextColor(BrandUi.NAVY)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(BrandUi.vSpace(act, 8))
            addView(qInput, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(act)
            .setTitle("✨ سؤال Gemini عن الملف")
            .setView(box)
            .setPositiveButton("اسأل") { _, _ ->
                val q = qInput.text.toString().trim().ifEmpty { "اقرأ هذا الملف ولخّص أهم ما فيه بنقاط واضحة." }
                val pd = ProgressDialog.show(act, "Gemini", "جاري قراءة الملف والإجابة...", true, false)
                Thread {
                    try {
                        val answer = GeminiAi.askAboutFile(act, item, q)
                        act.runOnUiThread {
                            pd.dismiss()
                            showAnswerDialog(act, "إجابة Gemini", answer)
                        }
                    } catch (e: Exception) {
                        act.runOnUiThread {
                            pd.dismiss()
                            showAnswerDialog(act, "تعذّر التنفيذ", e.message ?: "خطأ غير معروف")
                        }
                    }
                }.start()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showAskLibraryDialog(act: Activity, initialItems: List<Item>) {
        if (!ensureKey(act)) return
        val qInput = EditText(act).apply {
            hint = "مثال: أين ملفات الدراسة؟ أو ما أكبر 3 ملفات؟"
            background = BrandUi.roundedCard(act, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(act, 14), BrandUi.dp(act, 12), BrandUi.dp(act, 14), BrandUi.dp(act, 12))
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(act)
            setPadding(BrandUi.dp(act, 18), BrandUi.dp(act, 12), BrandUi.dp(act, 18), BrandUi.dp(act, 4))
            addView(qInput, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(act)
            .setTitle("💬 اسأل عن ملفاتك")
            .setView(box)
            .setPositiveButton("اسأل") { _, _ ->
                val q = qInput.text.toString().trim()
                if (q.isEmpty()) return@setPositiveButton
                val pd = ProgressDialog.show(act, "Gemini", "جاري تحليل ملفاتك...", true, false)
                Thread {
                    try {
                        val items = if (initialItems.isNotEmpty()) initialItems else Library.list()
                        val answer = GeminiAi.askAboutLibrary(act, items, q)
                        act.runOnUiThread {
                            pd.dismiss()
                            showAnswerDialog(act, "إجابة Gemini", answer)
                        }
                    } catch (e: Exception) {
                        act.runOnUiThread {
                            pd.dismiss()
                            showAnswerDialog(act, "تعذّر التنفيذ", e.message ?: "خطأ غير معروف")
                        }
                    }
                }.start()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun runAutoClassify(act: Activity, initialItems: List<Item>, onOrganized: () -> Unit) {
        val pd = ProgressDialog.show(act, "Gemini", "جاري تصنيف الملفات وإنشاء المجلدات...", true, false)
        Thread {
            try {
                val items = if (initialItems.isNotEmpty()) initialItems else Library.list()
                if (items.isEmpty()) {
                    act.runOnUiThread {
                        pd.dismiss()
                        Toast.makeText(act, "لا توجد ملفات لتصنيفها بعد", Toast.LENGTH_SHORT).show()
                    }
                    return@Thread
                }
                val validIds = items.map { it.id }.toSet()
                val assignments = GeminiAi.classifyFiles(act, items)
                var moved = 0
                val foldersUsed = mutableSetOf<String>()
                for ((id, path) in assignments) {
                    if (id !in validIds) continue
                    val fid = FolderStore.findOrCreateByPath(act, path)
                    if (fid.isNotEmpty()) {
                        FolderStore.moveFile(act, id, fid)
                        foldersUsed.add(path)
                        moved++
                    }
                }
                act.runOnUiThread {
                    pd.dismiss()
                    onOrganized()
                    showAnswerDialog(
                        act,
                        "تم التصنيف التلقائي ✅",
                        "تم ترتيب $moved ملف داخل ${foldersUsed.size} مجلد:\n\n" +
                            foldersUsed.sorted().joinToString("\n") { "• $it" }
                    )
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    pd.dismiss()
                    showAnswerDialog(act, "تعذّر التصنيف", e.message ?: "خطأ غير معروف")
                }
            }
        }.start()
    }

    fun showAnswerDialog(act: Activity, title: String, text: String) {
        val tv = TextView(act).apply {
            this.text = text
            textSize = 14f
            setTextColor(BrandUi.TEXT_DARK)
            setTextIsSelectable(true)
            setLineSpacing(4f, 1.25f)
            setPadding(BrandUi.dp(act, 18), BrandUi.dp(act, 14), BrandUi.dp(act, 18), BrandUi.dp(act, 14))
        }
        val scroll = ScrollView(act).apply { addView(tv) }
        AlertDialog.Builder(act)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("حسناً", null)
            .show()
    }
}
