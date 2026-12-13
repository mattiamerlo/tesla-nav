package it.mattiamerlo.teslanav

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

object Pal {
    const val BG = 0xFF0F141B.toInt()
    const val CARD = 0xFF1A2230.toInt()
    const val CARD2 = 0xFF243044.toInt()
    const val TEXT = 0xFFFFFFFF.toInt()
    const val SUB = 0xFF9AA7B8.toInt()
    const val ACCENT = 0xFF4FC3F7.toInt()
    const val ON_ACCENT = 0xFF06202C.toInt()
    const val OK = 0xFF6FCF97.toInt()
    const val WARN = 0xFFF2C94C.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radiusDp: Int = 16, stroke: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

fun Context.ripple(bg: Drawable, radiusDp: Int = 16): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, rounded(0xFFFFFFFF.toInt(), radiusDp))

fun Context.label(text: String, size: Float = 15f, bold: Boolean = false, color: Int = Pal.TEXT): TextView =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(0, dp(4), 0, dp(4))
    }

fun Context.sub(text: String, size: Float = 13f): TextView = label(text, size, color = Pal.SUB)

fun Context.section(text: String): TextView =
    label(text.uppercase(), 12f, true, Pal.ACCENT).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), dp(20), 0, dp(8))
    }

fun Context.mlp(topDp: Int = 0, bottomDp: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { setMargins(0, dp(topDp), 0, dp(bottomDp)) }

private fun Context.styledButton(text: String, bg: Int, fg: Int, stroke: Int?, onClick: () -> Unit): TextView =
    TextView(this).apply {
        this.text = text
        textSize = 16f
        setTextColor(fg)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = ripple(rounded(bg, 16, stroke))
        isClickable = true
        setOnClickListener { onClick() }
        layoutParams = mlp(5, 5)
    }

fun Context.primaryButton(text: String, onClick: () -> Unit): TextView =
    styledButton(text, Pal.ACCENT, Pal.ON_ACCENT, null, onClick)

fun Context.button(text: String, onClick: () -> Unit): TextView =
    styledButton(text, Pal.CARD2, Pal.TEXT, null, onClick)

fun Context.ghostButton(text: String, onClick: () -> Unit): TextView =
    styledButton(text, 0x00000000, Pal.ACCENT, 0x554FC3F7, onClick)

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(Pal.CARD, 18)
    setPadding(dp(16), dp(14), dp(16), dp(14))
    layoutParams = mlp(5, 5)
}

/** Cerchio colorato con l'icona del preferito. */
fun Context.iconBadge(look: Look, sizeDp: Int = 46): TextView = TextView(this).apply {
    text = look.icon
    textSize = sizeDp * 0.42f
    gravity = Gravity.CENTER
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(look.color)
    }
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply { marginEnd = dp(14) }
}

fun Context.vbox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.hbox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun weight(w: Float = 1f) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w)

fun Context.input(hint: String, value: String = "", singleLine: Boolean = true): EditText =
    EditText(this).apply {
        this.hint = hint
        setText(value)
        if (singleLine) setSingleLine()
        setTextColor(Pal.TEXT)
        setHintTextColor(0xFF5E6B7D.toInt())
        textSize = 16f
        background = rounded(Pal.CARD2, 12)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = mlp(4, 6)
    }

fun Context.page(content: LinearLayout): ScrollView = ScrollView(this).apply {
    fitsSystemWindows = true
    setBackgroundColor(Pal.BG)
    content.setPadding(dp(18), dp(18), dp(18), dp(28))
    addView(content)
}

fun TextView.oneLine(): TextView = apply {
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
}

/** Fila scorrevole di icone; "Auto" = icona scelta in base al nome. */
class IconPicker(private val ctx: Context, initial: String?) {
    var selected: String? = initial
        private set
    private val chips = ArrayList<Pair<String?, TextView>>()
    val view: View

    init {
        val row = ctx.hbox().apply { setPadding(0, ctx.dp(4), 0, ctx.dp(4)) }
        (listOf<String?>(null) + Icons.CHOICES).forEach { icon ->
            val chip = TextView(ctx).apply {
                text = icon ?: "Auto"
                textSize = if (icon == null) 14f else 22f
                setTextColor(Pal.TEXT)
                gravity = Gravity.CENTER
                minWidth = ctx.dp(48)
                setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ctx.dp(48)
                ).apply { marginEnd = ctx.dp(6) }
                setOnClickListener { select(icon) }
            }
            chips.add(icon to chip)
            row.addView(chip)
        }
        view = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        select(initial)
    }

    private fun select(icon: String?) {
        selected = icon
        chips.forEach { (i, v) ->
            v.background = if (i == icon) ctx.rounded(0x334FC3F7, 14, Pal.ACCENT) else ctx.rounded(Pal.CARD2, 14)
        }
    }
}
