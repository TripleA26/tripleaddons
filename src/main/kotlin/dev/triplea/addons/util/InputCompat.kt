package dev.triplea.addons.util

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import java.lang.reflect.Method

/**
 * Input values taken from the Minecraft that is actually running.
 *
 * Minecraft 26.3 switched from GLFW to SDL. That changed the mouse button numbers
 * (left click is 1 instead of 0) and the key codes (`KEY_RETURN` is 40 instead of 257, ...).
 * The `InputConstants.KEY_*` and `MOUSE_BUTTON_*` fields are compile-time constants, so the
 * values compiled against 26.2 get copied into the jar and do not match 26.3. Reading the
 * fields at runtime gives the values of the running version.
 */
object InputCompat {
    val MOUSE_BUTTON_LEFT: Int = read("MOUSE_BUTTON_LEFT")
    val MOUSE_BUTTON_RIGHT: Int = read("MOUSE_BUTTON_RIGHT")

    val KEY_A: Int = read("KEY_A")
    val KEY_C: Int = read("KEY_C")
    val KEY_F: Int = read("KEY_F")
    val KEY_V: Int = read("KEY_V")
    val KEY_X: Int = read("KEY_X")
    val KEY_Y: Int = read("KEY_Y")
    val KEY_Z: Int = read("KEY_Z")
    val KEY_RETURN: Int = read("KEY_RETURN")
    val KEY_ESCAPE: Int = read("KEY_ESCAPE")
    val KEY_NUMPADENTER: Int = read("KEY_NUMPADENTER")
    val KEY_BACKSPACE: Int = read("KEY_BACKSPACE")
    val KEY_DELETE: Int = read("KEY_DELETE")
    val KEY_LEFT: Int = read("KEY_LEFT")
    val KEY_RIGHT: Int = read("KEY_RIGHT")
    val KEY_HOME: Int = read("KEY_HOME")
    val KEY_END: Int = read("KEY_END")
    val KEY_UP: Int = read("KEY_UP")
    val KEY_DOWN: Int = read("KEY_DOWN")
    val KEY_R: Int = read("KEY_R")
    val KEY_L: Int = read("KEY_L")

    private val textInputManager: Any by lazy { Minecraft.getInstance().textInputManager() }
    private val startTextInput: Method? by lazy {
        runCatching { textInputManager.javaClass.getMethod("startTextInput", Any::class.java) }.getOrNull()
    }
    private val stopTextInput: Method? by lazy {
        runCatching { textInputManager.javaClass.getMethod("stopTextInput", Any::class.java) }.getOrNull()
    }

    /**
     * Minecraft 26.3 only sends typed characters while SDL text input is started for the focused field.
     * 26.2 always sends them and its TextInputManager has no `startTextInput(Object)` to call, so this
     * does nothing there.
     */
    fun setTextInputFocused(owner: Any, focused: Boolean) {
        val method = if (focused) startTextInput else stopTextInput
        if (method == null) return
        runCatching { method.invoke(textInputManager, owner) }
            .onFailure { System.err.println("[TripleAddons] Could not change the text input state: $it") }
    }

    private fun read(name: String): Int = InputConstants::class.java.getField(name).getInt(null)
}
