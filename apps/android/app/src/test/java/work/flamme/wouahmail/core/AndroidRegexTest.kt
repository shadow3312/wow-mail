package work.flamme.wouahmail.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AndroidRegexTest {
    /** Android's regex engine (ICU) rejects these at runtime, the JVM accepts them: a crash only on phones. */
    @Test
    fun noRegexSyntaxThatAndroidRejects() {
        val forbidden = listOf("(?U)", "UNICODE_CHARACTER_CLASS", "\\p{java", "\\p{Is")
        val offenders = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                forbidden.firstOrNull { line.contains(it) && !line.trimStart().startsWith("*") && !line.trimStart().startsWith("//") }?.let { "${file.name}:${i + 1} $it" }
            }
        }.toList()
        assertTrue("Syntaxe refusée par Android : $offenders", offenders.isEmpty())
    }

    @Test
    fun attributionWithNonBreakingSpaces() {
        val text = "Merci !\n\nLe lun. 6 déc. 2026 à 10:12, Claire Martin <claire@exemple.fr> a écrit :\n> Bonjour"
        val split = splitQuotedText(text)
        assertEquals("Merci !", split.body)
        assertTrue(split.quoted!!.startsWith("Le lun."))
        val block = parseQuoteBlock(split.quoted!!)
        assertEquals("claire@exemple.fr", block.address)
        assertEquals("Bonjour", block.text.trim())
    }
}
