package dev.xgimitv.home.ui

import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.message.LiveCard
import dev.xgimitv.home.core.message.MessageCards

/**
 * S10: the card of a message. It never takes focus, lives [MessageCards.LIFETIME_MS] and is announced politely. On
 * Home it sits above the Tip (D-5); on other screens at the bottom.
 */
object MessageCardView {
    private const val ENTER_MS = 240L
    private const val EXIT_MS = 400L

    /** Draws [card] into [layer]; [entering] is false when a card is only redrawn on another screen. */
    fun show(ui: Ui, layer: FrameLayout, card: LiveCard, onHome: Boolean, entering: Boolean) {
        layer.removeAllViews()
        val left = (MessageCards.LIFETIME_MS - (System.currentTimeMillis() - card.shownAtMs)).coerceIn(0, MessageCards.LIFETIME_MS)
        val bar = View(ui.context).apply { setBackgroundColor(ui.colors.accent) }
        val box = ui.frame().apply {
            background = ui.rounded(ui.colors.surface3, 28)
            clipToOutline = true
            addView(
                ui.column(Gravity.CENTER_VERTICAL).apply {
                    setPadding(ui.px(32), 0, ui.px(32), 0)
                    val glyph = if (card.source == MainActivity.APP_SOURCE) R.drawable.ic_alert else R.drawable.ic_bell
                    addView(
                        ui.row().apply {
                            addView(ui.icon(glyph, 24, ui.colors.fg2))
                            addView(ui.text(card.source, 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, left = 8))
                        },
                    )
                    addView(ui.text(card.line, 40, weight = Weight.STRONG, lineHeight = 1.15f), ui.size(Ui.MATCH, Ui.WRAP, top = 8))
                    addView(ui.receipt(card.receipt), ui.size(Ui.WRAP, Ui.WRAP, top = 8))
                },
                FrameLayout.LayoutParams(-1, -1),
            )
            addView(bar, FrameLayout.LayoutParams(-1, ui.px(6), Gravity.BOTTOM))
            contentDescription = "${card.source}: ${card.line}. ${card.receipt}"
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        layer.addView(box, ui.at(504, if (onHome) 154 else 850, 912, 176))
        if (!ui.animate) return
        bar.pivotX = 0f
        bar.scaleX = left.toFloat() / MessageCards.LIFETIME_MS
        bar.animate().scaleX(0f).setDuration(left).setInterpolator(LinearInterpolator()).start()
        if (entering) {
            box.alpha = 0f
            box.translationY = ui.px(24).toFloat()
            box.animate().alpha(1f).translationY(0f).setDuration(ENTER_MS).start()
        }
    }

    fun hide(ui: Ui, layer: FrameLayout) {
        val box = layer.getChildAt(0) ?: return
        if (!ui.animate) {
            layer.removeView(box)
        } else {
            box.animate().alpha(0f).setDuration(EXIT_MS).withEndAction { layer.removeView(box) }.start()
        }
    }
}
