package dev.parley.script

import org.mozilla.javascript.Callable
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Scriptable

/**
 * What scripts run in: no Java at all (no class is visible to a script), interpreted, and a call that runs past
 * [LIMIT_MS] is stopped, so a loop that never ends cannot freeze the game.
 */
internal object Sandbox : ContextFactory() {
    private const val LIMIT_MS = 250L
    private const val STARTED = "parley.started"

    /** Thrown to stop a script that ran too long. */
    class TooLong : Error("the script ran for more than ${LIMIT_MS} ms")

    override fun makeContext(): Context {
        val cx = super.makeContext()
        cx.optimizationLevel = -1
        cx.languageVersion = Context.VERSION_ES6
        cx.instructionObserverThreshold = 10_000
        cx.setClassShutter(ClassShutter { false })
        return cx
    }

    override fun observeInstructionCount(cx: Context, instructionCount: Int) {
        val started = cx.getThreadLocal(STARTED) as? Long ?: return
        if (System.nanoTime() - started > LIMIT_MS * 1_000_000) throw TooLong()
    }

    override fun doTopCall(callable: Callable, cx: Context, scope: Scriptable, thisObj: Scriptable?, args: Array<Any?>): Any? {
        cx.putThreadLocal(STARTED, System.nanoTime())
        return super.doTopCall(callable, cx, scope, thisObj, args)
    }

    /** A fresh scope with the standard objects (Object, Array, JSON, Math...) and nothing of Java. */
    fun scope(cx: Context): Scriptable = cx.initSafeStandardObjects()
}
