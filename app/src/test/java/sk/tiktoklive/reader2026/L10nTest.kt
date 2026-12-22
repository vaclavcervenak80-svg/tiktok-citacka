package sk.tiktoklive.reader2026

import org.junit.Assert.*
import org.junit.Test
import sk.tiktoklive.reader2026.i18n.L10n

class L10nTest {
    @Test fun supportedLanguages() {
        assertEquals(listOf("sk","cs","en","de","pl","hu","uk","ru"),
            L10n.supported.map { it.first })
    }
    @Test fun manualLanguageWins() {
        assertEquals("de", L10n.resolve("de"))
        assertEquals("uk", L10n.resolve("UK"))
    }
    @Test fun unsupportedFallsBackToEnglish() {
        assertEquals("en", L10n.resolve("fr"))
        assertEquals("en", L10n.resolve("xx"))
    }
    @Test fun everyLanguageHasWelcomeAndButtons() {
        for ((code, _) in L10n.supported) {
            assertTrue(L10n.t(code, "welcome_text").length > 50)
            assertTrue(L10n.t(code, "continue").isNotBlank())
            assertTrue(L10n.t(code, "test_sentence").isNotBlank())
            assertTrue(L10n.t(code, "gift_thanks", "Lion", "Janka").contains("Janka"))
            assertTrue(L10n.t(code, "voice_missing").isNotBlank())
            assertNotEquals("welcome_text", L10n.t(code, "welcome_text"))
        }
    }
    @Test fun localesMatch() {
        assertEquals("sk", L10n.locale("sk").language)
        assertEquals("uk", L10n.locale("uk").language)
        assertEquals("en", L10n.locale("fr").language)
    }
}
