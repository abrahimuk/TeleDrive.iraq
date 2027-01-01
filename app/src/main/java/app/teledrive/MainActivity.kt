package app.teledrive

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import org.drinkless.tdlib.TdApi

class MainActivity : Activity() {
    private lateinit var info: TextView
    private lateinit var first: EditText
    private lateinit var second: EditText
    private lateinit var ok: Button
    private lateinit var saved: Button
    private lateinit var channel: Button
    private lateinit var bot: Button
    private lateinit var move: Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        info = TextView(this).apply { textSize = 18f; setPadding(0, 0, 0, 32) }
        first = EditText(this); second = EditText(this)
        ok = Button(this)
        saved = Button(this).apply { text = "الرسائل المحفوظة"; setOnClickListener { Tg.choose("saved") } }
        channel = Button(this).apply { text = "قناة خاصة"; setOnClickListener { Tg.choose("channel") } }
        bot = Button(this).apply { text = "بوت (اكتب معرفه فوق)"; setOnClickListener { Tg.choose("bot", first.text.toString().trim()) } }
        move = Button(this).apply { text = "تغيير مكان الحفظ"; setOnClickListener { Tg.clearDestination() } }
        val change = Button(this).apply { text = "تغيير مفاتيح API"; setOnClickListener { Tg.changeKeys() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(48, 96, 48, 48)
            listOf(info, first, second, ok, saved, channel, bot, move, change).forEach { addView(it) }
        })
        Tg.start(this)
        if (android.os.Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }
    override fun onResume() {
        super.onResume()
        Tg.onChange = { render() }
        Tg.onError = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        render()
    }
    private fun step(text: String, hint: String?, button: String?, type: Int = InputType.TYPE_CLASS_TEXT, action: (String) -> Unit = {}) {
        info.text = text
        first.visibility = if (hint == null) View.GONE else View.VISIBLE
        first.hint = hint; first.inputType = type; first.text.clear()
        second.visibility = View.GONE
        ok.visibility = if (button == null) View.GONE else View.VISIBLE
        ok.text = button
        listOf(saved, channel, bot, move).forEach { it.visibility = View.GONE }
        ok.setOnClickListener { action(first.text.toString().trim()) }
    }
    private fun render() {
        if (Keys.load(this) == null) {
            step("ادخل مفاتيحك من my.telegram.org ثم API development tools", "api_id", "حفظ المفاتيح",
                InputType.TYPE_CLASS_NUMBER) { id ->
                val hash = second.text.toString().trim()
                val n = id.toIntOrNull()
                if (n == null || hash.isEmpty()) Tg.onError("اكمل الحقلين بشكل صحيح")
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
            is TdApi.AuthorizationStateWaitPhoneNumber -> step("رقم الهاتف مع رمز الدولة", "+964...", "ارسال الرمز",
                InputType.TYPE_CLASS_PHONE) { Tg.send(TdApi.SetAuthenticationPhoneNumber(it, null)) }
            is TdApi.AuthorizationStateWaitCode -> step("رمز التحقق الذي وصلك", "الرمز", "تأكيد",
                InputType.TYPE_CLASS_NUMBER) { Tg.send(TdApi.CheckAuthenticationCode(it)) }
            is TdApi.AuthorizationStateWaitPassword -> step("كلمة سر التحقق بخطوتين", "كلمة السر", "دخول",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) { Tg.send(TdApi.CheckAuthenticationPassword(it)) }
            is TdApi.AuthorizationStateReady -> if (Tg.chatId == 0L) {
                step("وين تريد تحفظ ملفاتك؟", "@معرف_البوت (للبوت فقط)", null)
                listOf(saved, channel, bot).forEach { it.visibility = View.VISIBLE }
            } else {
                step("جاهز. افتح تطبيق الملفات واختر Tele Drive من القائمة الجانبية.", null, null)
                move.visibility = View.VISIBLE
                ok.visibility = View.VISIBLE
                ok.text = "الاستوديو وملفاتي"
                ok.setOnClickListener { startActivity(android.content.Intent(this, GalleryActivity::class.java)) }
            }
            else -> step("جاري الاتصال...", null, null)
        }
    }
}
