package dev.parley.script

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mozilla.javascript.Context
import org.mozilla.javascript.RhinoException

class SandboxTest {
    private fun run(source: String): Any? = Sandbox.call { cx: Context -> cx.evaluateString(Sandbox.scope(cx), source, "test.js", 1, null) }

    @Test
    fun plainJavaScriptWorks() {
        assertEquals(6.0, (run("[1, 2, 3].map(x => x * 2).reduce((a, b) => a + b, 0) / 2") as Number).toDouble())
        assertEquals("hi bob", run("`hi \${'bob'}`").toString())
        assertEquals("[1,2]", run("JSON.stringify([1, 2])").toString())
    }

    @Test
    fun noJavaIsReachable() {
        for (source in listOf("java.lang.System.exit(0)", "Packages.java.lang.System", "importPackage(java.io)", "new java.io.File('x')", "Java.type('java.lang.System')")) {
            assertThrows(RhinoException::class.java, { run(source) }, source)
        }
    }

    @Test
    fun anEndlessLoopIsStopped() {
        val e = assertThrows(Throwable::class.java) { run("while (true) {}") }
        assertTrue(e is Sandbox.TooLong || e.cause is Sandbox.TooLong, e.toString())
    }
}
