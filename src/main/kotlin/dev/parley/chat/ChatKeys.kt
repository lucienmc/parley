package dev.parley.chat

import dev.parley.Parley
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import org.lwjgl.glfw.GLFW

/**
 * The chat's tab shortcuts, Ctrl+1 to 9 and Ctrl+Tab: the character their key press also makes is not text.
 * Ctrl+2 to 8 come through as control codes the box drops anyway, but Ctrl+1 (and 9) often come through as the
 * digit itself. Taken in the keyboard handler, before the screen: another mod (Chat Patches) has its own
 * ChatScreen.charTyped, and only one of the two would be there.
 *
 * Ctrl+1 still typed its digit, by a way not found: so a shortcut also takes out of the box a digit typed just
 * before it (some input stacks send the character first) and puts the box back if one shows up just after.
 */
object ChatKeys {
    /** A shortcut was just used: the character that comes next is its own. */
    @JvmField
    var swallowChar = false

    /**
     * Ctrl without Alt: Ctrl+Alt is AltGr on some layouts, which types characters. The keys as they are held
     * count too, not only the event's flags: a character an input method (fcitx, ibus) commits comes without them.
     */
    @JvmStatic
    fun ctrlOnly(mods: Int): Boolean {
        val ctrl = mods and GLFW.GLFW_MOD_CONTROL != 0 || Screen.hasControlDown()
        val alt = mods and GLFW.GLFW_MOD_ALT != 0 || Screen.hasAltDown()
        return ctrl && !alt
    }

    /** Whether a character typed in the chat is a shortcut's rather than text: a digit with Ctrl held, whichever key the layout gave it. */
    @JvmStatic
    fun swallow(codePoint: Int, mods: Int): Boolean {
        val shortcut = swallowChar || (isDigit(codePoint) && ctrlOnly(mods) && Parley.active())
        // a character comes right after its own key press, never after another
        swallowChar = false
        if (!shortcut) {
            lastChar = codePoint
            lastCharAt = System.currentTimeMillis()
        }
        return shortcut
    }

    /** How long around a shortcut's key press its digit is looked for. */
    private const val NEAR_MS = 150L

    private var lastChar = 0
    private var lastCharAt = 0L

    /** The box as a shortcut left it, until [guardUntil]. */
    private var before: String? = null
    private var cursorBefore = 0
    private var guardUntil = 0L

    private fun isDigit(c: Int) = c in '0'.code..'9'.code

    /** A tab shortcut was used in the chat: its digit, if it got in just before, comes out, and the box is watched for one just after. */
    @JvmStatic
    fun shortcutUsed(input: EditBox) {
        val now = System.currentTimeMillis()
        val cursor = input.cursorPosition
        val value = input.value
        if (isDigit(lastChar) && now - lastCharAt < NEAR_MS && cursor > 0 && value[cursor - 1].code == lastChar) {
            input.deleteChars(-1)
        }
        lastChar = 0
        before = input.value
        cursorBefore = input.cursorPosition
        guardUntil = now + NEAR_MS
    }

    /** Each frame of the chat: a digit that got into the box just after a shortcut is taken back out. */
    @JvmStatic
    fun guard(input: EditBox) {
        val was = before ?: return
        if (System.currentTimeMillis() > guardUntil) {
            before = null
            return
        }
        val now = input.value
        if (now == was) return
        before = null
        val added = now.length == was.length + 1 && now.removeRange(cursorBefore, cursorBefore + 1) == was && cursorBefore < now.length
        if (added && isDigit(now[cursorBefore].code)) {
            input.value = was
            input.cursorPosition = cursorBefore
        }
    }
}
