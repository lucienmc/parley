package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TranslateTest {
    @Test
    fun readsDeeplsAnswer() {
        val r = Translate.parse("""{"translations":[{"detected_source_language":"FR","text":"Hello everyone"}]}""")
        assertEquals("Hello everyone", r.text)
        assertEquals("fr", r.from)
    }

    @Test
    fun gameLanguageToDeepls() {
        assertEquals("EN-US", Translate.target("en_us"))
        assertEquals("EN-GB", Translate.target("en_gb"))
        assertEquals("FR", Translate.target("fr_fr"))
        assertEquals("PT-BR", Translate.target("pt_br"))
        assertEquals("ZH-HANT", Translate.target("zh_tw"))
    }
}
