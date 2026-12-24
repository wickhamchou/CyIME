package com.kingzcheung.xime.service

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** 首次解锁前只提交单个字符，不读写用户存储，也不保留输入内容。 */
internal class DirectBootKeyboard(private val ime: InputMethodService) : LinearLayout(ime) {
    private enum class Page { LETTERS, SYMBOLS, NUMBERS }

    private val density = resources.displayMetrics.density
    private val rowHeight = (resources.configuration.screenHeightDp / 7).coerceIn(36, 54)
    private val letterKeys = mutableListOf<Button>()
    private var page = Page.LETTERS
    private var shifted = false

    init {
        orientation = VERTICAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        setBackgroundColor(Color.rgb(29, 31, 36))
        setPadding(dp(3), dp(4), dp(3), dp(4))
    }

    fun startInput(info: EditorInfo?) {
        showPage(if (EditorInfoClassifier.isNumberEditor(info)) Page.NUMBERS else Page.LETTERS)
    }

    private fun showPage(next: Page) {
        page = next
        shifted = false
        letterKeys.clear()
        removeAllViews()
        when (page) {
            Page.NUMBERS -> {
                listOf("123", "456", "789").forEach { row().characters(it) }
                row().apply {
                    key("ABC") { showPage(Page.LETTERS) }
                    characters("0")
                    backspace()
                }
                row().enter()
            }
            Page.LETTERS -> {
                row().characters("1234567890")
                row().characters("qwertyuiop")
                row().characters("asdfghjkl")
                row().apply {
                    key("⇧", 1.5f) { toggleShift() }
                    characters("zxcvbnm")
                    backspace()
                }
                row().apply {
                    key("#+=", 2f) { showPage(Page.SYMBOLS) }
                    characters(",")
                    space()
                    characters(".")
                    enter()
                }
            }
            Page.SYMBOLS -> {
                row().characters("!@#\$%^&*()")
                row().characters("-_=+[]{}<>")
                row().characters("\\|;:'\"`~/?")
                row().apply {
                    key("ABC", 2f) { showPage(Page.LETTERS) }
                    characters(".,")
                    backspace()
                }
                row().apply {
                    space()
                    enter()
                }
            }
        }
    }

    private fun toggleShift() {
        shifted = !shifted
        letterKeys.forEach { it.text = if (shifted) it.text.toString().uppercase() else it.text.toString().lowercase() }
    }

    private fun LinearLayout.characters(chars: String) {
        for (char in chars) {
            val button = key(char.toString()) {
                val value = if (shifted) char.uppercaseChar() else char
                ime.currentInputConnection?.commitText(value.toString(), 1)
                if (shifted && char.isLetter()) toggleShift()
            }
            if (char.isLetter()) letterKeys.add(button)
        }
    }

    private fun LinearLayout.space() = key("␣", 4f) { ime.currentInputConnection?.commitText(" ", 1) }

    private fun LinearLayout.backspace() = key("⌫", 1.5f) { ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }

    private fun LinearLayout.enter() = key("↵", 2f) {
        if (!ime.sendDefaultEditorAction(true)) ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun dp(value: Int) = (value * density).roundToInt()

    private fun row() = LinearLayout(context).also {
        addView(it, LayoutParams(LayoutParams.MATCH_PARENT, dp(rowHeight)))
    }

    private fun LinearLayout.key(label: String, weight: Float = 1f, press: () -> Unit): Button {
        val button = Button(context, null, 0).apply {
            text = label
            isAllCaps = false
            isSoundEffectsEnabled = false
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            setTextColor(Color.WHITE)
            textSize = if (label.length > 1) 15f else 19f
            val fill = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(if (weight > 1f) Color.rgb(53, 71, 94) else Color.rgb(62, 65, 73))
            }
            background = RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), fill, null)
            setOnClickListener { press() }
        }
        val gap = dp(2)
        addView(button, LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply { setMargins(gap, gap, gap, gap) })
        return button
    }
}
