package com.ankitpolar.pcdrop

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import kotlin.math.roundToInt

internal object Palette {
    val background = Color.rgb(11, 13, 21)
    val card = Color.rgb(24, 27, 40)
    val line = Color.rgb(40, 44, 61)
    val soft = Color.rgb(39, 43, 63)
    val ink = Color.rgb(244, 246, 255)
    val muted = Color.rgb(167, 176, 201)
    val blue = Color.rgb(161, 174, 255)
    val green = Color.rgb(87, 230, 185)
    val red = Color.rgb(255, 147, 154)
    val primary = Color.rgb(96, 90, 231)
    val cyan = Color.rgb(117, 213, 255)
}

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.surface(fill: Int, radius: Int, border: Int? = null, end: Int? = null) =
    GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        if (end != null) {
            orientation = GradientDrawable.Orientation.TL_BR
            colors = intArrayOf(fill, end)
        } else setColor(fill)
        if (border != null) setStroke(dp(1), border)
    }

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

internal fun LinearLayout.put(
    child: View, top: Int = 0, start: Int = 0,
    width: Int = if (orientation == LinearLayout.VERTICAL) MATCH_PARENT else WRAP_CONTENT,
    height: Int = WRAP_CONTENT, weight: Float = 0f
) {
    addView(child, LinearLayout.LayoutParams(
        if (width > 0) context.dp(width) else width,
        if (height > 0) context.dp(height) else height, weight
    ).apply {
        topMargin = context.dp(top)
        marginStart = context.dp(start)
    })
}

internal fun View.pad(x: Int, y: Int = x) {
    setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))
}

internal fun Context.label(value: CharSequence, size: Int = 14, color: Int = Palette.ink,
                           bold: Boolean = false, lines: Int = Int.MAX_VALUE) = TextView(this).apply {
    text = value
    textSize = size.toFloat()
    setTextColor(color)
    includeFontPadding = false
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    if (lines != Int.MAX_VALUE) {
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
    }
    setLineSpacing(0f, 1.13f)
}

internal fun Context.icon(@DrawableRes res: Int, tint: Int, size: Int): Drawable =
    requireNotNull(getDrawable(res)).mutate().apply {
        setTint(tint)
        setBounds(0, 0, dp(size), dp(size))
    }

internal fun Context.tile(@DrawableRes res: Int, tint: Int, fill: Int, radius: Int = 15) =
    ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        background = surface(fill, radius)
        pad(11)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

internal fun View.action(shape: Drawable, click: () -> Unit) {
    background = RippleDrawable(ColorStateList.valueOf(0x32B9C9FF), shape, null)
    setOnClickListener { click() }
    isFocusable = true
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.Button"
        }
    }
}

internal fun Context.button(title: String, @DrawableRes res: Int, click: () -> Unit,
                            fill: Int = Palette.primary, ink: Int = Color.WHITE): TextView =
    label(title, 15, ink, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        pad(12, 10)
        // Center the icon and label as a single unit, including on wide buttons.
        val align = if (android.os.Build.VERSION.SDK_INT >= 29) android.text.style.DynamicDrawableSpan.ALIGN_CENTER
            else android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM
        val image = android.text.style.ImageSpan(icon(res, ink, 18), align)
        val caption = android.text.SpannableString("   $title")
        caption.setSpan(image, 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text = caption
        contentDescription = title
        action(surface(fill, 15, end = if (fill == Palette.primary) 0xFF525BDC.toInt() else null), click)
    }

internal fun Context.iconButton(title: String, @DrawableRes res: Int, click: () -> Unit) =
    ImageView(this).apply {
        contentDescription = title
        pad(12)
        setImageResource(res)
        setColorFilter(Palette.muted)
        action(surface(Palette.card, 24), click)
    }
