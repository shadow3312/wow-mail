package work.flamme.wouahmail.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class HistoryBubblesTest {
    private val f = "Flamme Du Ciel WASSANGOU <\nflammewassangou@gmail.com>"
    private val b = "Benicia Moussana <\nmoussanabenicia@gmail.com>"
    private fun q(text: String) = text.split("\n").joinToString("\n") {
        (if (it.startsWith(">")) ">$it" else "> $it").replace(Regex("^> $"), ">")
    }
    private fun reply(own: String, attribution: String, quoted: String) = "$own\n\n$attribution a écrit :\n\n${q(quoted)}\n"
    private fun t(d: Int, h: Int, m: Int) = Calendar.getInstance().apply { clear(); set(2026, 10, d, h, m, 0) }.timeInMillis

    private val hello = "Hello tu es partie avec ma machine 😭"
    private val ouiJeSais = reply("Oui je sais !\nOn fait comment alors ?\nTon stand-up c'est à 15h, tu vas passer prendre ta machine le matin ?", "Le jeu. 5 nov. 2026 à 21:09, $b", hello)
    private val ouiJePasserai = reply("Oui je passerai", "Le jeu. 5 nov. 2026 à 21:55, $f", ouiJeSais)
    private val tuPrends = reply("Tu prends ton bus pour aller au boulot où?", "Le jeu. 5 nov. 2026 à 23:02, $b", ouiJePasserai)
    private val boulot = reply("je suis déjà au boulot\nBonjour", "Le jeu. 5 nov. 2026 à 23:02, $b", tuPrends)
    private val a13h = reply("À 13h", "Le ven. 6 nov. 2026 à 10:13, $f", boulot)
    private val depose = reply("oui je le dépose là bas", "Le ven. 6 nov. 2026 à 10:15, $b", a13h)
    private val merci = reply("Merci très cher", "Le ven. 6 nov. 2026 à 10:16, $f", depose)
    private val bisou = reply("Bisou", "Le ven. 6 nov. 2026 à 10:20, $b", merci)
    private val scanne = reply("Tu as scanné mon WhatsApp ?", "Le ven. 6 nov. 2026 à 10:21, $f", bisou)
    private val demande = "On demande d'abord\n\nLe ven. 6 nov. 2026 à 10:57, Benicia Moussana <moussanabenicia@gmail.com> a écrit :\n\n${q(scanne)}\n"

    private fun msg(id: String, body: String, at: Long, who: String) =
        HistorySource(id, body, at, who, if (who == "F") "flammewassangou@gmail.com" else "moussanabenicia@gmail.com")

    private val messages = listOf(
        msg("ouiJeSais", ouiJeSais, t(5, 21, 55), "F"),
        msg("boulot", boulot, t(6, 10, 13), "F"),
        msg("depose", depose, t(6, 10, 16), "F"),
        msg("bisou", bisou, t(6, 10, 21), "F"),
        msg("scanne", scanne, t(6, 10, 57), "B"),
        msg("demande", demande, t(6, 11, 1), "B"),
        msg("oui", "Oui", t(6, 14, 0), "B"),
        msg("hello", "Hello", t(6, 14, 1), "B"),
    )

    @Test fun everyMissingMessageOnceInOrder() {
        val result = historyBubbles(messages)
        assertEquals(
            listOf(hello, "Oui je passerai", "Tu prends ton bus pour aller au boulot où?", "À 13h", "Merci très cher"),
            result.bubbles.map { it.text },
        )
        assertTrue(result.bubbles.all { it.senderName == "Benicia Moussana" })
        assertEquals(t(5, 21, 9), result.bubbles[0].receivedAt)
        for (id in listOf("demande", "scanne", "bisou", "depose", "boulot", "ouiJeSais")) assertTrue(id, id in result.covered)
        assertEquals("On demande d'abord", splitQuotedText(demande).body)
        assertNull(quoteOnlyText(demande))
    }

    @Test fun parsesAttributionDates() {
        assertEquals(t(20, 11, 7), parseAttributionDate("ven. 20 nov. 2026, 11:07"))
        assertEquals(t(5, 23, 2), parseAttributionDate("jeu. 5 nov. 2026 à 23:02"))
        val pm = Calendar.getInstance().apply { clear(); set(2026, 0, 5, 21, 0, 0) }.timeInMillis
        assertEquals(pm, parseAttributionDate("Mon, Jan 5, 2026, 9:00 PM"))
        assertNull(parseAttributionDate("hier"))
    }
}
