package app.teledrive

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

object BrandUi {
    val NAVY = 0xFF00337C.toInt()
    val BLUE = 0xFF0077E6.toInt()
    val SKY = 0xFF1AA3FF.toInt()
    val ICE = 0xFFEAF5FF.toInt()
    val ICE_BORDER = 0xFFC5E4FB.toInt()
    val BG = 0xFFF4F8FC.toInt()
    val SURFACE = 0xFFFFFFFF.toInt()
    val TEXT_DARK = 0xFF0D213F.toInt()
    val TEXT_MUTED = 0xFF5D7390.toInt()
    val SUCCESS_TEXT = 0xFF0B7A55.toInt()
    val SUCCESS_BG = 0xFFE0F7EE.toInt()
    val WARN_TEXT = 0xFF9A5200.toInt()
    val WARN_BG = 0xFFFFF3DC.toInt()

    fun dp(ctx: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), ctx.resources.displayMetrics).toInt()

    fun roundedCard(ctx: Context, fill: Int = SURFACE, radiusDp: Int = 20, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(fill)
            if (strokeDp > 0 && strokeColor != 0) setStroke(dp(ctx, strokeDp), strokeColor)
        }

    fun gradientPill(ctx: Context, start: Int = NAVY, end: Int = SKY, radiusDp: Int = 16): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(start, end)).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
        }

    /**
     * خلفية الهوية البصرية: تدرج كحلي -> أزرق سماوي مع نمط المثلثات الهندسية
     * المستوحاة مباشرة من الشعار والهوية البصرية.
     */
    fun headerDrawable(ctx: Context): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return

            // التدرج الأساسي
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(NAVY, BLUE, SKY),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(b, paint)
            paint.shader = null

            // أقواس انسيابية ناعمة باللون السماوي الفاتح
            paint.color = 0x22FFFFFF
            canvas.drawCircle(w * 0.12f, h * 0.08f, h * 0.65f, paint)
            paint.color = 0x16FFFFFF
            canvas.drawCircle(w * 0.92f, h * 0.72f, h * 0.75f, paint)

            // نمط المثلثات الهندسية (الهوية البصرية) في الأسفل والزوايا
            val triSize = dp(ctx, 28).toFloat()
            val triStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = dp(ctx, 1).coerceAtLeast(1).toFloat()
                color = 0x38FFFFFF
            }
            val triFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0x14FFFFFF
            }
            val path = Path()
            val cols = (w / triSize).toInt() + 2
            val rows = 3
            val startY = h - triSize * rows
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val x = c * triSize - (if (r % 2 == 1) triSize / 2f else 0f)
                    val y = startY + r * triSize * 0.86f
                    path.reset()
                    if ((r + c) % 2 == 0) {
                        path.moveTo(x, y + triSize * 0.86f)
                        path.lineTo(x + triSize / 2f, y)
                        path.lineTo(x + triSize, y + triSize * 0.86f)
                    } else {
                        path.moveTo(x, y)
                        path.lineTo(x + triSize, y)
                        path.lineTo(x + triSize / 2f, y + triSize * 0.86f)
                    }
                    path.close()
                    if ((r + c) % 3 == 0) canvas.drawPath(path, triFill)
                    canvas.drawPath(path, triStroke)
                }
            }
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    fun primaryButton(ctx: Context, label: String): Button = Button(ctx).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(SURFACE)
        typeface = Typeface.DEFAULT_BOLD
        background = gradientPill(ctx, NAVY, BLUE, 16)
        elevation = dp(ctx, 3).toFloat()
        minHeight = dp(ctx, 52)
        setPadding(dp(ctx, 20), dp(ctx, 12), dp(ctx, 20), dp(ctx, 12))
    }

    fun secondaryButton(ctx: Context, label: String): Button = Button(ctx).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(NAVY)
        typeface = Typeface.DEFAULT_BOLD
        background = roundedCard(ctx, ICE, 14, ICE_BORDER, 1)
        elevation = 0f
        minHeight = dp(ctx, 46)
        setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
    }

    fun outlineButton(ctx: Context, label: String): Button = Button(ctx).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(TEXT_MUTED)
        background = roundedCard(ctx, SURFACE, 14, ICE_BORDER, 1)
        elevation = 0f
        minHeight = dp(ctx, 44)
        setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
    }

    fun styledInput(ctx: Context): EditText = EditText(ctx).apply {
        textSize = 15f
        setTextColor(TEXT_DARK)
        setHintTextColor(0xFF8EA3BE.toInt())
        background = roundedCard(ctx, 0xFFF7FAFE.toInt(), 14, ICE_BORDER, 1)
        setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 14))
        minHeight = dp(ctx, 50)
    }

    fun card(ctx: Context, padDp: Int = 18): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedCard(ctx, SURFACE, 20, 0xFFE3EEF8.toInt(), 1)
        elevation = dp(ctx, 2).toFloat()
        val p = dp(ctx, padDp)
        setPadding(p, p, p, p)
    }

    fun statusBadge(ctx: Context, text: String, bgColor: Int, textColor: Int): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 12f
        setTextColor(textColor)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = roundedCard(ctx, bgColor, 50)
        setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5))
    }

    fun vSpace(ctx: Context, dpVal: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(ctx, dpVal))
    }

    fun hSpace(ctx: Context, dpVal: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(ctx, dpVal), 1)
    }
}
