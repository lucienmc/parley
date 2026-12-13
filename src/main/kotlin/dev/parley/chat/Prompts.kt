package dev.parley.chat

/**
 * Things waiting for an answer from you (a teleport request, an invite...), which a server asks in chat lines and
 * a mod turns into a [Prompt]: Parley shows each as a banner with buttons at the top of the open chat, and in the
 * HUD's DM widget while the chat is closed. The mod hides the lines; [show] and [dismiss] are all it does here.
 */
object Prompts {
    /** One button: [run] answers, and the prompt goes unless [keep]. */
    class Action(val label: String, val primary: Boolean = false, val keep: Boolean = false, val run: () -> Unit)

    /**
     * [title] what it is ("Teleport request"), [text] who and what, [face] a player's face to show, [color] the
     * banner's stripe, [ms] how long it stands from now (0: until answered or dismissed).
     */
    class Prompt(
        val title: String,
        val text: String,
        val color: Int,
        val actions: List<Action>,
        val face: String? = null,
        val ms: Long = 0,
    ) {
        val at = System.currentTimeMillis()

        /** What is left of its time, from 1 to 0; 1 when it has none. */
        fun left(): Float = if (ms <= 0) 1f else (1f - (System.currentTimeMillis() - at).toFloat() / ms).coerceIn(0f, 1f)

        fun expired(): Boolean = ms > 0 && System.currentTimeMillis() - at >= ms
    }

    private val all = ArrayList<Prompt>()

    /** Shows [p], newest first. */
    fun show(p: Prompt) {
        all.add(0, p)
    }

    fun dismiss(p: Prompt) {
        all.remove(p)
    }

    /** Those still standing, newest first. */
    @JvmStatic
    fun live(): List<Prompt> {
        all.removeIf { it.expired() }
        return all.toList()
    }

    /** Runs [a] of [p]: the prompt goes, unless the button keeps it. */
    fun answer(p: Prompt, a: Action) {
        if (!a.keep) dismiss(p)
        a.run()
    }
}
