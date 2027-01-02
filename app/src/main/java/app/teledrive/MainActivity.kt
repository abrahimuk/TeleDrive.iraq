package app.teledrive

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.*
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var badge: TextView
    private lateinit var info: TextView
    private lateinit var formCard: LinearLayout
    private lateinit var readyBox: LinearLayout
    private lateinit var storageInfo: TextView
    private lateinit var webdavBadge: TextView
    private lateinit var first: EditText
    private lateinit var second: EditText
    private lateinit var ok: Button
    private lateinit var saved: Button
    private lateinit var channel: Button
    private lateinit var bot: Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BrandUi.NAVY
        window.navigationBarColor = BrandUi.BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(this@MainActivity)
            background = BrandUi.ambientBackground(this@MainActivity)
        }

        // ====== الترويسة البصرية (Header) ======
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = BrandUi.headerDrawable(this@MainActivity)
            setPadding(BrandUi.dp(this@MainActivity, 20), BrandUi.dp(this@MainActivity, 32),
                BrandUi.dp(this@MainActivity, 20), BrandUi.dp(this@MainActivity, 34))
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.brand_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = BrandUi.roundedCard(this@MainActivity, Color.WHITE, 16)
            val p = BrandUi.dp(this@MainActivity, 4)
            setPadding(p, p, p, p)
            elevation = BrandUi.dp(this@MainActivity, 4).toFloat()
        }
        val logoLp = LinearLayout.LayoutParams(BrandUi.dp(this, 62), BrandUi.dp(this, 62))
        BrandUi.attachSoftPulse(logo)
        brandRow.addView(logo, logoLp)
        brandRow.addView(BrandUi.hSpace(this, 14))

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "Tele Drive"
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "tagline")
            textSize = 13f
            setTextColor(0xFFE3F2FF.toInt())
        })
        brandRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        brandRow.addView(TextView(this).apply {
            text = "🌐"
            textSize = 20f
            gravity = Gravity.CENTER
            background = BrandUi.roundedCard(this@MainActivity, 0x2EFFFFFF, 12)
            setPadding(BrandUi.dp(this@MainActivity, 10), BrandUi.dp(this@MainActivity, 6),
                BrandUi.dp(this@MainActivity, 10), BrandUi.dp(this@MainActivity, 6))
            setOnClickListener { showLanguageDialog() }
        })
        header.addView(brandRow)
        header.addView(BrandUi.vSpace(this, 14))

        badge = BrandUi.statusBadge(this, "جاري الاتصال...", 0x2FFFFFFF, Color.WHITE)
        val badgeWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(badge)
        }
        header.addView(badgeWrap)
        root.addView(header)

        // ====== المحتوى الرئيسي (قابل للتمرير) ======
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrandUi.dp(this@MainActivity, 16), BrandUi.dp(this@MainActivity, 16),
                BrandUi.dp(this@MainActivity, 16), BrandUi.dp(this@MainActivity, 28))
        }

        // بطاقة الإعداد / تسجيل الدخول
        formCard = BrandUi.card(this, 20)
        info = TextView(this).apply {
            textSize = 16f
            setTextColor(BrandUi.TEXT_DARK)
            typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(4f, 1.2f)
        }
        first = BrandUi.styledInput(this)
        second = BrandUi.styledInput(this)
        ok = BrandUi.primaryButton(this, "متابعة")
        saved = BrandUi.secondaryButton(this, "الرسائل المحفوظة").apply {
            setOnClickListener { Tg.choose("saved") }
        }
        channel = BrandUi.secondaryButton(this, "قناة خاصة جديدة").apply {
            setOnClickListener { Tg.choose("channel") }
        }
        bot = BrandUi.secondaryButton(this, "بوت (اكتب معرفه بالأعلى)").apply {
            setOnClickListener { Tg.choose("bot", first.text.toString().trim()) }
        }

        formCard.addView(info)
        formCard.addView(BrandUi.vSpace(this, 14))
        formCard.addView(first, LinearLayout.LayoutParams(-1, -2))
        formCard.addView(BrandUi.vSpace(this, 10))
        formCard.addView(second, LinearLayout.LayoutParams(-1, -2))
        formCard.addView(BrandUi.vSpace(this, 14))
        formCard.addView(ok, LinearLayout.LayoutParams(-1, -2))
        formCard.addView(saved, LinearLayout.LayoutParams(-1, -2).apply { topMargin = BrandUi.dp(this@MainActivity, 8) })
        formCard.addView(channel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = BrandUi.dp(this@MainActivity, 8) })
        formCard.addView(bot, LinearLayout.LayoutParams(-1, -2).apply { topMargin = BrandUi.dp(this@MainActivity, 8) })
        body.addView(formCard)
        BrandUi.animateEnter(formCard, 60)

        // لوحة التحكم الرئيسية بعد تسجيل الدخول
        readyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // بطاقة مساحة التخزين (1 مليون GB)
        val storageCard = BrandUi.card(this, 18)
        val storageRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        storageRow.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "storage_title")
            textSize = 15f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))
        storageRow.addView(BrandUi.statusBadge(this, "1,000,000 GB", BrandUi.ICE, BrandUi.BLUE))
        storageCard.addView(storageRow)
        storageCard.addView(BrandUi.vSpace(this, 8))
        storageInfo = TextView(this).apply {
            text = I18n.t(this@MainActivity, "storage_hint")
            textSize = 12.5f
            setTextColor(BrandUi.TEXT_MUTED)
        }
        storageCard.addView(storageInfo)
        storageCard.addView(BrandUi.vSpace(this, 10))
        val barTrack = FrameLayout(this).apply {
            background = BrandUi.roundedCard(this@MainActivity, BrandUi.ICE, 50)
        }
        val barFill = View(this).apply {
            background = BrandUi.gradientPill(this@MainActivity, BrandUi.NAVY, BrandUi.SKY, 50)
        }
        barTrack.addView(barFill, FrameLayout.LayoutParams(BrandUi.dp(this, 18), BrandUi.dp(this, 10)))
        storageCard.addView(barTrack, LinearLayout.LayoutParams(-1, BrandUi.dp(this, 10)))
        readyBox.addView(storageCard)
        readyBox.addView(BrandUi.vSpace(this, 12))

        // زر ربط بتطبيقات أخرى (يفتح تعليمات ورابط السيرفر)
        val linkCard = BrandUi.card(this, 16)
        val linkHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        linkHeader.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "link_title")
            textSize = 15f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))
        webdavBadge = BrandUi.statusBadge(this, "WebDAV", BrandUi.SUCCESS_BG, BrandUi.SUCCESS_TEXT)
        linkHeader.addView(webdavBadge)
        linkCard.addView(linkHeader)
        linkCard.addView(BrandUi.vSpace(this, 8))
        linkCard.addView(BrandUi.secondaryButton(this, I18n.t(this@MainActivity, "link_btn")).apply {
            setOnClickListener { showConnectAppsDialog() }
        }, LinearLayout.LayoutParams(-1, -2))
        readyBox.addView(linkCard)
        readyBox.addView(BrandUi.vSpace(this, 12))

                // بطاقة الرفع الرئيسية
        val uploadCard = BrandUi.card(this, 20)
        uploadCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "upload_title")
            textSize = 18f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        })
        uploadCard.addView(BrandUi.vSpace(this, 4))
        uploadCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "upload_desc")
            textSize = 13f
            setTextColor(BrandUi.TEXT_MUTED)
            setLineSpacing(2f, 1.25f)
        })
        uploadCard.addView(BrandUi.vSpace(this, 16))
        uploadCard.addView(BrandUi.primaryButton(this, I18n.t(this@MainActivity, "upload_btn")).apply {
            setOnClickListener { pickFiles() }
        }, LinearLayout.LayoutParams(-1, -2))
        readyBox.addView(uploadCard)
        readyBox.addView(BrandUi.vSpace(this, 12))

        // صف البطاقتين السريعتين
        val gridRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val galleryCard = BrandUi.card(this, 16).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { startActivity(Intent(this@MainActivity, GalleryActivity::class.java)) }
        }
        galleryCard.addView(TextView(this).apply {
            text = "🗂"
            textSize = 26f
            gravity = Gravity.CENTER
        })
        galleryCard.addView(BrandUi.vSpace(this, 6))
        galleryCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "gallery_title")
            textSize = 14f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })
        galleryCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "gallery_sub")
            textSize = 11f
            setTextColor(BrandUi.TEXT_MUTED)
            gravity = Gravity.CENTER
        })

        val destCard = BrandUi.card(this, 16).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { Tg.clearDestination() }
        }
        destCard.addView(TextView(this).apply {
            text = "☁"
            textSize = 26f
            gravity = Gravity.CENTER
        })
        destCard.addView(BrandUi.vSpace(this, 6))
        destCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "dest_title")
            textSize = 14f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })
        destCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "dest_sub")
            textSize = 11f
            setTextColor(BrandUi.TEXT_MUTED)
            gravity = Gravity.CENTER
        })

        gridRow.addView(galleryCard, LinearLayout.LayoutParams(0, -2, 1f))
        gridRow.addView(BrandUi.hSpace(this, 12))
        gridRow.addView(destCard, LinearLayout.LayoutParams(0, -2, 1f))
        readyBox.addView(gridRow)
        readyBox.addView(BrandUi.vSpace(this, 12))

        // بطاقة نصيحة المشاركة السريعة
        val tipCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = BrandUi.roundedCard(this@MainActivity, BrandUi.ICE, 18, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(this@MainActivity, 16), BrandUi.dp(this@MainActivity, 14),
                BrandUi.dp(this@MainActivity, 16), BrandUi.dp(this@MainActivity, 14))
        }
        tipCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "tip_title")
            textSize = 14f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        })
        tipCard.addView(BrandUi.vSpace(this, 4))
        tipCard.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "tip_desc")
            textSize = 12.5f
            setTextColor(BrandUi.TEXT_MUTED)
            setLineSpacing(2f, 1.25f)
        })
        readyBox.addView(tipCard)

        body.addView(readyBox)
        BrandUi.animateEnter(readyBox, 120)
        body.addView(BrandUi.vSpace(this, 16))

        // زر تغيير مفاتيح API أسفل الشاشة
        // زر مدير الملفات المحلي ومجلد teledrive للمزامنة التلقائية
        body.addView(BrandUi.secondaryButton(this, "📂  مدير الملفات المحلي (ومجلد teledrive)").apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, LocalFilesActivity::class.java)) }
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(BrandUi.vSpace(this, 10))

        // زر تنظيف التخزين المؤقت يدوياً (التنظيف التلقائي لكل ما هو أقدم من يومين مفعّل)
        body.addView(BrandUi.outlineButton(this, "🧹  تنظيف التخزين المؤقت (تلقائي كل يومين)").apply {
            setOnClickListener {
                CacheCleaner.cleanOldCache(this@MainActivity, 0L) { freed, count ->
                    val sz = Formatter.formatFileSize(this@MainActivity, freed)
                    Toast.makeText(this@MainActivity, "تم تنظيف $count ملف مؤقت ($sz)", Toast.LENGTH_LONG).show()
                }
            }
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(BrandUi.vSpace(this, 10))

        // زر مساعد الذكاء الاصطناعي (Gemini API)
        body.addView(BrandUi.secondaryButton(this, "✨  مساعد الذكاء الاصطناعي (Gemini API)").apply {
            setOnClickListener { AiDialogs.showHub(this@MainActivity, { emptyList() }) }
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(BrandUi.vSpace(this, 10))

        // زر البروكسي لتجاوز حظر تيليغرام (متاح قبل وبعد تسجيل الدخول)
        body.addView(BrandUi.secondaryButton(this, "🛡  إعدادات البروكسي (لتجاوز حظر تيليغرام)").apply {
            setOnClickListener { showProxyDialog() }
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(BrandUi.vSpace(this, 10))

        body.addView(BrandUi.outlineButton(this, I18n.t(this@MainActivity, "api_btn")).apply {
            setOnClickListener { Tg.changeKeys() }
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(BrandUi.vSpace(this, 16))

        // ====== بطاقة المطوّر ======
        val devCard = BrandUi.card(this, 16)
        val devHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        devHeader.addView(TextView(this).apply {
            text = I18n.t(this@MainActivity, "dev_credit")
            textSize = 15f
            setTextColor(BrandUi.NAVY)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))
        devHeader.addView(BrandUi.statusBadge(this, I18n.t(this@MainActivity, "dev_badge"), BrandUi.ICE, BrandUi.BLUE))
        devCard.addView(devHeader)
        devCard.addView(BrandUi.vSpace(this, 12))

        fun socialChip(label: String, handle: String, url: String): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BrandUi.roundedCard(this@MainActivity, 0xFFF4F9FF.toInt(), 12, BrandUi.ICE_BORDER, 1)
            setPadding(BrandUi.dp(this@MainActivity, 14), BrandUi.dp(this@MainActivity, 10),
                BrandUi.dp(this@MainActivity, 14), BrandUi.dp(this@MainActivity, 10))
            setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 13f
                setTextColor(BrandUi.NAVY)
                typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(this@MainActivity).apply {
                text = handle
                textSize = 13f
                setTextColor(BrandUi.BLUE)
                typeface = Typeface.DEFAULT_BOLD
            })
        }

        devCard.addView(socialChip("تيليغرام", "@F_T_II", "https://t.me/F_T_II"), LinearLayout.LayoutParams(-1, -2))
        devCard.addView(BrandUi.vSpace(this, 8))
        devCard.addView(socialChip("إنستغرام", "a.ibrahim_albasri", "https://instagram.com/a.ibrahim_albasri"), LinearLayout.LayoutParams(-1, -2))
        devCard.addView(BrandUi.vSpace(this, 8))
        devCard.addView(socialChip("GitHub", "abrahimuk", "https://github.com/abrahimuk"), LinearLayout.LayoutParams(-1, -2))
        body.addView(devCard)

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        Tg.start(this)
        CacheCleaner.cleanOldCache(this)
        UpdateChecker.check(this)
        if (LocalSyncWatcher.hasStoragePermission(this)) {
            LocalSyncWatcher.ensureTeledriveDir()
        }
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        handleShareIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        Tg.onChange = { render() }
        Tg.onError = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        render()
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = if (Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                if (uri != null) uris.add(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = if (Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                if (list != null) uris.addAll(list)
            }
        }
        if (uris.isNotEmpty()) {
            uploadUris(uris)
            intent.action = Intent.ACTION_MAIN
        }
    }

    private fun pickFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, 200)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 200 || resultCode != RESULT_OK || data == null) return
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        } ?: data.data?.let { uris.add(it) }
        if (uris.isNotEmpty()) uploadUris(uris)
    }

    private fun uploadUris(uris: List<Uri>) {
        Toast.makeText(this, "جاري تجهيز ورفع ${uris.size} ملف...", Toast.LENGTH_SHORT).show()
        Thread {
            for (uri in uris) {
                try {
                    val name = queryName(uri).replace('/', '_')
                    val dir = File(filesDir, "up/" + UUID.randomUUID()).apply { mkdirs() }
                    val target = File(dir, name)
                    contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (target.length() > 0) {
                        Tg.awaitReady()
                        Tg.upload(target)
                    } else {
                        target.delete()
                    }
                    dir.delete()
                } catch (e: Exception) {
                    runOnUiThread {
                        Toast.makeText(this, "فشل الرفع: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }.start()
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "file_${System.currentTimeMillis()}"
        }
        return "file_${System.currentTimeMillis()}"
    }

    private fun showProxyDialog() {
        val current = ProxyManager.load(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = I18n.layoutDir(this@MainActivity)
            setPadding(BrandUi.dp(this@MainActivity, 18), BrandUi.dp(this@MainActivity, 12),
                BrandUi.dp(this@MainActivity, 18), BrandUi.dp(this@MainActivity, 8))
        }
        val statusText = if (current != null) "مفعّل حالياً: ${current.summary()}" else "غير مفعّل (اتصال مباشر)"
        container.addView(TextView(this).apply {
            text = "$statusText\n\nللاستخدام في الدول التي تحظر تيليغرام (مثل العراق)، الصق رابط بروكسي تيليغرام (MTProto أو SOCKS5) أو أدخل البيانات يدوياً."
            textSize = 13f
            setTextColor(BrandUi.TEXT_MUTED)
        })
        container.addView(BrandUi.vSpace(this, 10))
        val linkInput = BrandUi.styledInput(this).apply {
            hint = "https://t.me/proxy?server=...&port=...&secret=..."
            textDirection = View.TEXT_DIRECTION_LTR
        }
        val serverInput = BrandUi.styledInput(this).apply {
            hint = "السيرفر (Server) مثل: proxy.example.com"
            textDirection = View.TEXT_DIRECTION_LTR
            if (current != null) setText(current.server)
        }
        val portInput = BrandUi.styledInput(this).apply {
            hint = "المنفذ (Port) مثل: 443"
            inputType = InputType.TYPE_CLASS_NUMBER
            textDirection = View.TEXT_DIRECTION_LTR
            if (current != null) setText(current.port.toString())
        }
        val secretInput = BrandUi.styledInput(this).apply {
            hint = "السر (Secret لـ MTProto) — اختياري"
            textDirection = View.TEXT_DIRECTION_LTR
            if (current != null) setText(current.secret)
        }
        container.addView(linkInput, LinearLayout.LayoutParams(-1, -2))
        container.addView(BrandUi.vSpace(this, 8))
        container.addView(serverInput, LinearLayout.LayoutParams(-1, -2))
        container.addView(BrandUi.vSpace(this, 8))
        container.addView(portInput, LinearLayout.LayoutParams(-1, -2))
        container.addView(BrandUi.vSpace(this, 8))
        container.addView(secretInput, LinearLayout.LayoutParams(-1, -2))

        AlertDialog.Builder(this)
            .setTitle("🛡 البروكسي وتجاوز الحظر")
            .setView(container)
            .setPositiveButton("تفعيل البروكسي") { _, _ ->
                val rawLink = linkInput.text.toString().trim()
                val cfg = if (rawLink.isNotEmpty()) {
                    ProxyManager.parseLink(rawLink)
                } else {
                    val srv = serverInput.text.toString().trim()
                    val prt = portInput.text.toString().trim().toIntOrNull()
                    val sec = secretInput.text.toString().trim()
                    if (srv.isNotEmpty() && prt != null && prt in 1..65535) {
                        ProxyManager.Config(
                            type = if (sec.isNotEmpty()) "mtproto" else "socks5",
                            server = srv,
                            port = prt,
                            secret = sec
                        )
                    } else null
                }
                if (cfg != null) {
                    ProxyManager.saveAndApply(this, cfg)
                    Toast.makeText(this, "تم تفعيل البروكسي: ${cfg.summary()}", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "تحقق من رابط البروكسي أو بيانات السيرفر والمنفذ", Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("إيقاف البروكسي") { _, _ ->
                ProxyManager.disable(this)
                Toast.makeText(this, "تم إيقاف البروكسي (اتصال مباشر)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(I18n.t(this@MainActivity, "close"), null)
            .show()
    }

    private fun showLanguageDialog() {
        val names = I18n.LANGUAGES.map { it.nativeName }.toTypedArray()
        val currentIdx = I18n.LANGUAGES.indexOfFirst { it.code == I18n.currentCode(this) }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(I18n.t(this@MainActivity, "lang_title"))
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                I18n.setLang(this, I18n.LANGUAGES[which].code)
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(I18n.t(this@MainActivity, "close"), null)
            .show()
    }

    private fun showConnectAppsDialog() {
        WebDavServer.start(this)
        if (::webdavBadge.isInitialized) {
            webdavBadge.text = if (WebDavServer.running) "WebDAV نشط" else "WebDAV"
        }
        val stateText = if (WebDavServer.running) "● السيرفر نشط وجاهز للاتصال" else "جاري تشغيل السيرفر..."
        val message = buildString {
            append("$stateText\n\n")
            append("بيانات السيرفر المحلي (WebDAV):\n")
            append("• الرابط: ${WebDavServer.URL}\n")
            append("• المضيف (Host): 127.0.0.1\n")
            append("• المنفذ (Port): ${WebDavServer.PORT}\n")
            append("• اسم المستخدم / كلمة السر: اتركها فارغة\n\n")
            append("طريقة الربط في «مدير الملفات +»: \n")
            append("1. افتح مدير الملفات + واختر «بعيد».\n")
            append("2. اضغط «إضافة موقع بعيد» ثم اختر WebDAV.\n")
            append("3. ضع الرابط ${WebDavServer.URL} واضغط موافق.\n\n")
            append("كما يعمل بنفس الطريقة مع: Solid Explorer وMixPlorer.")
        }
        AlertDialog.Builder(this)
            .setTitle("الربط بتطبيقات أخرى")
            .setMessage(message)
            .setPositiveButton(I18n.t(this@MainActivity, "copy_url")) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Tele Drive WebDAV", WebDavServer.URL))
                Toast.makeText(this, "تم نسخ الرابط: ${WebDavServer.URL}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(I18n.t(this@MainActivity, "close"), null)
            .show()
    }

    private fun refreshStorageStats() {
        Thread {
            runCatching {
                val items = Library.list()
                val usedBytes = items.sumOf { it.size }
                val usedText = Formatter.formatFileSize(this, usedBytes)
                runOnUiThread {
                    if (::storageInfo.isInitialized) {
                        storageInfo.text = "المستخدم: $usedText من 1,000,000 GB  •  عدد الملفات: ${items.size}"
                    }
                    if (::webdavBadge.isInitialized) {
                        webdavBadge.text = if (WebDavServer.running) "WebDAV نشط" else "WebDAV"
                    }
                }
            }
        }.start()
    }

    private fun setStatus(text: String, bg: Int, fg: Int) {
        badge.text = text
        badge.setTextColor(fg)
        badge.background = BrandUi.roundedCard(this, bg, 50)
    }

    private fun step(text: String, hint: String?, button: String?, type: Int = InputType.TYPE_CLASS_TEXT, action: (String) -> Unit = {}) {
        formCard.visibility = View.VISIBLE
        readyBox.visibility = View.GONE
        info.text = text
        first.visibility = if (hint == null) View.GONE else View.VISIBLE
        first.hint = hint; first.inputType = type; first.text.clear()
        first.textDirection = if (type == InputType.TYPE_CLASS_PHONE || type == InputType.TYPE_CLASS_NUMBER) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_ANY_RTL
        second.visibility = View.GONE
        ok.visibility = if (button == null) View.GONE else View.VISIBLE
        ok.isEnabled = true
        ok.text = button
        listOf(saved, channel, bot).forEach { it.visibility = View.GONE }
        ok.setOnClickListener {
            ok.isEnabled = false
            action(first.text.toString().trim())
            ok.postDelayed({ ok.isEnabled = true }, 2500)
        }
    }

    private fun render() {
        if (Keys.load(this) == null) {
            setStatus("إعداد مفاتيح API مطلوب", BrandUi.WARN_BG, BrandUi.WARN_TEXT)
            step("أدخل مفاتيحك من موقع my.telegram.org ثم API development tools", "api_id", "حفظ المفاتيح",
                InputType.TYPE_CLASS_NUMBER) { id ->
                val hash = second.text.toString().trim()
                val n = id.toIntOrNull()
                if (n == null || hash.isEmpty()) Tg.onError("أكمل الحقلين بشكل صحيح")
                else {
                    Keys.save(this, n, hash)
                    if (Tg.state is TdApi.AuthorizationStateWaitTdlibParameters) Tg.setParameters()
                    render()
                }
            }
            second.visibility = View.VISIBLE; second.hint = "api_hash"; second.text.clear()
            return
        }
        when (Tg.state) {
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                setStatus("يتطلب تسجيل الدخول", BrandUi.WARN_BG, BrandUi.WARN_TEXT)
                step("أدخل رقم الهاتف مع رمز الدولة", "+964...", "إرسال رمز التحقق",
                    InputType.TYPE_CLASS_PHONE) { Tg.send(TdApi.SetAuthenticationPhoneNumber(it, null)) }
            }
            is TdApi.AuthorizationStateWaitCode -> {
                setStatus("بانتظار رمز التحقق", BrandUi.WARN_BG, BrandUi.WARN_TEXT)
                step("أدخل رمز التحقق الذي وصلك على تيليغرام", "الرمز", "تأكيد الرمز",
                    InputType.TYPE_CLASS_NUMBER) { Tg.send(TdApi.CheckAuthenticationCode(it)) }
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                setStatus("التحقق بخطوتين", BrandUi.WARN_BG, BrandUi.WARN_TEXT)
                step("أدخل كلمة سر التحقق بخطوتين", "كلمة السر", "دخول",
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) { Tg.send(TdApi.CheckAuthenticationPassword(it)) }
            }
            is TdApi.AuthorizationStateReady -> if (Tg.chatId == 0L) {
                setStatus("اختر مكان الحفظ", BrandUi.ICE, BrandUi.NAVY)
                step("أين تفضّل حفظ ملفاتك على تيليغرام؟", "@معرف_البوت (لخيار البوت فقط)", null)
                listOf(saved, channel, bot).forEach { it.visibility = View.VISIBLE }
            } else {
                setStatus(I18n.t(this@MainActivity, "connected"), BrandUi.SUCCESS_BG, BrandUi.SUCCESS_TEXT)
                formCard.visibility = View.GONE
                readyBox.visibility = View.VISIBLE
                WebDavServer.start(this)
                webdavBadge.text = if (WebDavServer.running) "WebDAV نشط" else "WebDAV"
                refreshStorageStats()
            }
            else -> {
                setStatus(I18n.t(this@MainActivity, "connecting"), 0x2FFFFFFF, Color.WHITE)
                step("جاري الاتصال بخوادم تيليغرام، انتظر لحظة...", null, null)
            }
        }
    }
}
