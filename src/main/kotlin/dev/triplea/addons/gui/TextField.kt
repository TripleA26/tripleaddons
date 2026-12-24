/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/ui/utils/TextInputHandler.kt
 *
 * Which took it from Odin
 * Copyright (c) 2025, odtheking
 * under the BSD-3-Clause license https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/LICENSE
 * https://github.com/odtheking/OdinFabric/blob/c55825af8b8b1080421cf90f61d5a3bdd5e42f14/src/main/kotlin/com/odtheking/odin/utils/ui/TextInputHandler.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.InputCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Single-line text field with a real cursor.
 *
 *  - Left / Right move the cursor, Ctrl+Left / Ctrl+Right jump word by word, Home / End go to the ends
 *  - Shift + any of those selects; mouse click places the cursor, drag selects,
 *    double click selects a word, triple click selects everything
 *  - Backspace / Delete (Ctrl = whole word), Ctrl+A / C / X / V, Ctrl+Z undo, Ctrl+Y (or Ctrl+Shift+Z) redo
 *  - Enter calls [onSubmit]; Esc is left to the screen (it closes it)
 *
 * The text itself lives outside (through [getText] / [setText]) so it can be the config value directly.
 */
class TextField(
    private val getText: () -> String,
    private val setText: (String) -> Unit,
    private val maxLength: Int,
    private val acceptChar: (Char) -> Boolean = { it.code >= 32 && it.code != 127 },
    private val onSubmit: () -> Unit = {},
    /** Called when the field loses the focus (click outside, Enter in a message box, tab change...). */
    private val onBlur: () -> Unit = {},
    /** Secret fields (webhook URL): shown as asterisks while they don't have the focus. */
    private val masked: Boolean = false,
) {

    private companion object {
        const val PAD = 7
        const val MUTED = 0xFF8A90A6.toInt()
        const val MAX_UNDO = 100
        const val MULTI_CLICK_MS = 350L
    }

    private class Snapshot(val text: String, val caret: Int)

    private val text: String get() = getText()
    private val font get() = Minecraft.getInstance().font

    var focused = false
        private set

    private var caret = 0
    private var anchor = 0 // other end of the selection; equal to caret when nothing is selected
    private var scrollX = 0
    private var blinkStart = 0L
    private var dragging = false
    private var lastClickAt = 0L
    private var clicks = 0
    private var lastMouseX = Int.MIN_VALUE

    // Where the field was drawn the last time (used for the mouse)
    private var ax = 0
    private var ay = 0
    private var aw = 0
    private var ah = 0

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var lastEditWasTyping = false

    // ───────────────────────── Focus ─────────────────────────
    fun focus() {
        if (focused) return
        applyFocus(true)
        caret = text.length
        anchor = caret
        blinkStart = System.currentTimeMillis()
    }

    /** Focused with everything selected, so what you type replaces it. */
    fun focusAll() {
        focus()
        anchor = 0
        caret = text.length
    }

    fun unfocus() {
        if (!focused) return
        applyFocus(false)
        dragging = false
        anchor = caret
        onBlur()
    }

    /** 26.3 needs SDL text input started while a field has the focus, or typed letters never arrive. */
    private fun applyFocus(value: Boolean) {
        if (focused == value) return
        focused = value
        InputCompat.setTextInputFocused(this, value)
    }

    // ───────────────────────── Drawing ─────────────────────────
    fun draw(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, mouseX: Int, color: Int, placeholder: String? = null, paint: ((String) -> Component)? = null) {
        ax = x
        ay = y
        aw = w
        ah = h
        clampState()

        if (dragging && mouseX != lastMouseX) {
            caret = indexAt(mouseX)
            blinkStart = System.currentTimeMillis()
        }
        lastMouseX = mouseX

        val innerW = w - PAD * 2
        val cursorX = font.width(text.substring(0, caret))
        if (cursorX - scrollX > innerW) scrollX = cursorX - innerW
        if (cursorX - scrollX < 0) scrollX = cursorX
        scrollX = scrollX.coerceIn(0, max(0, font.width(text) - innerW + 1))

        val tx = x + PAD - scrollX
        ctx.enableScissor(x + 2, y + 1, x + w - 2, y + h - 1)

        if (focused && caret != anchor) {
            val sx = tx + font.width(text.substring(0, min(caret, anchor)))
            val ex = tx + font.width(text.substring(0, max(caret, anchor)))
            ctx.fill(sx, y + 4, ex, y + h - 4, AddonsConfig.accentSelection)
        }

        val hide = masked && !focused && text.isNotEmpty()
        if (text.isEmpty() && !focused && placeholder != null) {
            ctx.text(font, placeholder, x + PAD, y + 6, MUTED, false)
        } else if (hide) {
            ctx.text(font, "*".repeat(min(text.length, 40)), x + PAD, y + 6, color, false)
        } else {
            if (paint != null) ctx.text(font, paint(text), tx, y + 6, color, false) else ctx.text(font, text, tx, y + 6, color, false)
        }

        if (focused && ((System.currentTimeMillis() - blinkStart) / 500) % 2 == 0L) {
            val cx = tx + cursorX
            ctx.fill(cx, y + 4, cx + 1, y + h - 4, AddonsConfig.accent)
        }
        ctx.disableScissor()
    }

    // ───────────────────────── Mouse ─────────────────────────
    /** Returns true if the click was on this field. Clicking anywhere else removes the focus. */
    fun mouseClicked(mx: Int, my: Int, button: Int): Boolean {
        val inside = mx >= ax && mx < ax + aw && my >= ay && my < ay + ah
        if (!inside) {
            unfocus()
            return false
        }
        if (button != InputCompat.MOUSE_BUTTON_LEFT) return false

        val now = System.currentTimeMillis()
        clicks = if (now - lastClickAt < MULTI_CLICK_MS) clicks + 1 else 1
        lastClickAt = now

        applyFocus(true)
        dragging = true
        blinkStart = now
        lastEditWasTyping = false
        clampState()

        when (clicks) {
            1 -> {
                caret = indexAt(mx)
                anchor = caret
            }
            2 -> selectWordAt(indexAt(mx))
            else -> {
                anchor = 0
                caret = text.length
                clicks = 0
            }
        }
        return true
    }

    fun mouseReleased() {
        dragging = false
    }

    // ───────────────────────── Keyboard ─────────────────────────
    fun keyPressed(event: KeyEvent): Boolean {
        if (!focused) return false
        clampState()
        val ctrl = event.hasControlDown()
        val shift = event.hasShiftDown()

        when (event.key) {
            InputCompat.KEY_RETURN, InputCompat.KEY_NUMPADENTER -> {
                onSubmit()
                return true
            }
            InputCompat.KEY_BACKSPACE -> {
                if (caret != anchor) deleteSelection()
                else if (caret > 0) edit(if (ctrl) wordStart(caret) else prevIndex(caret), caret, "", typing = false)
                return true
            }
            InputCompat.KEY_DELETE -> {
                if (caret != anchor) deleteSelection()
                else if (caret < text.length) edit(caret, if (ctrl) wordEnd(caret) else nextIndex(caret), "", typing = false)
                return true
            }
            InputCompat.KEY_LEFT, InputCompat.KEY_RIGHT -> {
                val right = event.key == InputCompat.KEY_RIGHT
                caret = when {
                    ctrl -> if (right) wordEnd(caret) else wordStart(caret)
                    !shift && caret != anchor -> if (right) max(caret, anchor) else min(caret, anchor)
                    else -> if (right) nextIndex(caret) else prevIndex(caret)
                }
                if (!shift) anchor = caret
                moved()
                return true
            }
            InputCompat.KEY_HOME -> {
                caret = 0
                if (!shift) anchor = caret
                moved()
                return true
            }
            InputCompat.KEY_END -> {
                caret = text.length
                if (!shift) anchor = caret
                moved()
                return true
            }
        }

        if (ctrl) {
            when (event.key) {
                InputCompat.KEY_A -> {
                    anchor = 0
                    caret = text.length
                    moved()
                    return true
                }
                InputCompat.KEY_C -> {
                    copySelection()
                    return true
                }
                InputCompat.KEY_X -> {
                    if (caret != anchor) {
                        copySelection()
                        deleteSelection()
                    }
                    return true
                }
                InputCompat.KEY_V -> {
                    insert(Minecraft.getInstance().keyboardHandler.clipboard.orEmpty())
                    return true
                }
                InputCompat.KEY_Z -> {
                    if (shift) redo() else undo()
                    return true
                }
                InputCompat.KEY_Y -> {
                    redo()
                    return true
                }
            }
        }
        return false
    }

    fun charTyped(event: CharacterEvent): Boolean {
        if (!focused) return false
        insert(String(Character.toChars(event.codepoint)), typing = true)
        return true
    }

    // ───────────────────────── Editing ─────────────────────────
    private fun insert(raw: String, typing: Boolean = false) {
        val cleaned = raw.replace('\r', ' ').replace('\n', ' ')
        val filtered = buildString { for (c in cleaned) if (acceptChar(c)) append(c) }

        val selected = abs(caret - anchor)
        val room = (maxLength - (text.length - selected)).coerceAtLeast(0)
        var piece = filtered.take(room)
        if (piece.isNotEmpty() && piece.last().isHighSurrogate()) piece = piece.dropLast(1) // never cut an emoji in half
        if (piece.isEmpty()) return

        edit(min(caret, anchor), max(caret, anchor), piece, typing)
    }

    /** Puts [piece] where the cursor is (at the end if you weren't writing) and keeps the focus. */
    fun add(piece: String) {
        focus()
        clampState()
        insert(piece)
    }

    private fun deleteSelection() {
        if (caret == anchor) return
        edit(min(caret, anchor), max(caret, anchor), "", typing = false)
    }

    /** Replaces text[from, to) with [insert] and puts the cursor after it. */
    private fun edit(from: Int, to: Int, insert: String, typing: Boolean) {
        val f = from.coerceIn(0, text.length)
        val t = to.coerceIn(f, text.length)
        // Letters typed one after another count as one undo step
        if (!(typing && lastEditWasTyping)) pushUndo()
        lastEditWasTyping = typing
        redoStack.clear()

        setText(text.substring(0, f) + insert + text.substring(t))
        caret = f + insert.length
        anchor = caret
        blinkStart = System.currentTimeMillis()
    }

    private fun copySelection() {
        if (caret == anchor) return
        Minecraft.getInstance().keyboardHandler.clipboard =
            text.substring(min(caret, anchor), max(caret, anchor))
    }

    private fun pushUndo() {
        undoStack.addLast(Snapshot(text, caret))
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
    }

    private fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(Snapshot(text, caret))
        restore(previous)
    }

    private fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(Snapshot(text, caret))
        restore(next)
    }

    private fun restore(s: Snapshot) {
        setText(s.text.take(maxLength))
        caret = s.caret.coerceIn(0, text.length)
        anchor = caret
        lastEditWasTyping = false
        blinkStart = System.currentTimeMillis()
    }

    // ───────────────────────── Cursor helpers ─────────────────────────
    private fun moved() {
        lastEditWasTyping = false
        blinkStart = System.currentTimeMillis()
    }

    private fun clampState() {
        caret = caret.coerceIn(0, text.length)
        anchor = anchor.coerceIn(0, text.length)
    }

    private fun prevIndex(i: Int): Int = when {
        i <= 0 -> 0
        i >= 2 && text[i - 1].isLowSurrogate() && text[i - 2].isHighSurrogate() -> i - 2
        else -> i - 1
    }

    private fun nextIndex(i: Int): Int = when {
        i >= text.length -> text.length
        text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> i + 2
        else -> i + 1
    }

    /** Start of the word to the left (skips spaces first). */
    private fun wordStart(from: Int): Int {
        var p = from
        while (p > 0 && text[p - 1].isWhitespace()) p--
        while (p > 0 && !text[p - 1].isWhitespace()) p--
        return p
    }

    /** Start of the next word to the right (skips the rest of this word, then the spaces). */
    private fun wordEnd(from: Int): Int {
        var p = from
        while (p < text.length && !text[p].isWhitespace()) p++
        while (p < text.length && text[p].isWhitespace()) p++
        return p
    }

    private fun selectWordAt(index: Int) {
        var start = index
        var end = index
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        while (end < text.length && !text[end].isWhitespace()) end++
        anchor = start
        caret = end
    }

    /** Character index closest to a mouse x position. */
    private fun indexAt(mouseX: Int): Int {
        val rel = mouseX - (ax + PAD) + scrollX
        var i = 0
        while (i < text.length) {
            val next = nextIndex(i)
            val left = font.width(text.substring(0, i))
            val right = font.width(text.substring(0, next))
            if (rel < (left + right) / 2) break
            i = next
        }
        return i
    }
}
