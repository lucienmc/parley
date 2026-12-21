package dev.parley.chat

/** The channels' order as the player dragged them, by name: kept apart from the channels, which come and go with the server. */
object ChannelOrder {
    /** [names], in the order kept in [order]; one not in it stays after the one before it. */
    fun arrange(names: List<String>, order: List<String>): List<String> = with(order.filter { it in names }, names)

    /**
     * The order to keep once the channel at [from] of [shown] is dropped before the one at [slot] (their count: at
     * the end). Channels in [order] not shown now keep their place after the one before them.
     */
    fun moved(shown: List<String>, order: List<String>, from: Int, slot: Int): List<String> {
        val names = shown.toMutableList()
        val name = names.removeAt(from)
        names.add((if (slot > from) slot - 1 else slot).coerceIn(0, names.size), name)
        return with(names, order)
    }

    /** [base], and what [from] has more, each after the one before it in [from]. */
    private fun with(base: List<String>, from: List<String>): List<String> {
        val out = base.distinct().toMutableList()
        for ((i, name) in from.withIndex()) {
            if (name !in out) out.add(if (i == 0) 0 else out.indexOf(from[i - 1]) + 1, name)
        }
        return out
    }
}
