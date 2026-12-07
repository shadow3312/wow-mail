package work.flamme.wouahmail.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuoteTest {
    @Test fun wrappedGmailAttributionWithNoBreakSpace() {
        val quoted = "Le ven. 6 nov. 2026 à 21:38, Benicia Moussana <\nb@gmail.com> a écrit :\n\n> Malheureusement"
        assertEquals(SplitQuote("+242 06 689 3975", quoted), splitQuotedText("+242 06 689 3975\n\n$quoted"))
    }

    @Test fun foldsFrenchHistory() {
        val text = "Parfait, à demain !\n\nLe mar. 10 nov. 2026 à 14:03, Alice Martin <alice@example.com>\na écrit :\n> On se voit à 10h ?"
        assertEquals(
            SplitQuote("Parfait, à demain !", "Le mar. 10 nov. 2026 à 14:03, Alice Martin <alice@example.com>\na écrit :\n> On se voit à 10h ?"),
            splitQuotedText(text),
        )
    }

    @Test fun foldsEnglishOutlookAndTrailingQuotes() {
        assertEquals("Sure.", splitQuotedText("Sure.\n\nOn Tue, Nov 10, 2026 Bob wrote:\n> ok?").body)
        assertEquals("Vu.", splitQuotedText("Vu.\n\nDe : Bob <b@x.fr>\nEnvoyé : mardi 10 novembre\nObjet : test").body)
        assertEquals(SplitQuote("Oui", "> question\n> suite"), splitQuotedText("Oui\n\n> question\n> suite"))
        assertEquals(SplitQuote("Bonjour\nà tous", null), splitQuotedText("Bonjour\nà tous"))
        assertNull(splitQuotedText("> seulement une citation").quoted)
    }

    @Test fun onDemandeIsOwnText() {
        val text = "On demande d'abord\n\nLe ven. 6 nov. 2026 à 10:57, Benicia <b@x.com> a écrit :\n\n> Tu as scanné ?"
        assertEquals("On demande d'abord", splitQuotedText(text).body)
        assertNull(quoteOnlyText(text))
    }

    @Test fun parsesQuoteBlocks() {
        val block = parseQuoteBlock(
            "Le sam. 6 juin 2026, 16:06, Euloge Ngouma - Akieni Academy <\neuloge.ngouma@akieni.com> a écrit :\n\n> Bonjour Flamme,\n>\n> Félicitations !\n> > Ancienne citation\n",
        )
        assertEquals(
            QuoteBlock("Euloge Ngouma - Akieni Academy", "euloge.ngouma@akieni.com", "sam. 6 juin 2026, 16:06", "Bonjour Flamme,\n\nFélicitations !\n> Ancienne citation"),
            block,
        )
        val en = parseQuoteBlock("On Mon, Jan 5, 2026 at 9:00 AM Bob <bob@x.com> wrote:\n> Hi")
        assertEquals("Bob", en.author)
        assertEquals("bob@x.com", en.address)
        assertEquals("Hi", en.text)
        assertEquals(QuoteBlock(null, null, null, "juste\nune citation"), parseQuoteBlock("> juste\n> une citation"))
    }

    @Test fun peelsDeeplyNestedHistory() {
        val history = listOf(
            "Le ven. 6 nov. 2026 à 10:13, Flamme <", "f@x.com> a écrit :", "",
            "> je suis déjà au boulot", "> Bonjour", ">",
            "> Le jeu. 5 nov. 2026 à 23:02, Benicia Moussana <", "> b@x.com> a écrit :", ">",
            ">> Oui je passerai", ">>",
            ">> Le jeu. 5 nov. 2026 à", ">> 21:55, Flamme <", ">> f@x.com> a écrit :", ">>",
            ">>> Oui je sais !",
        ).joinToString("\n")
        val first = parseQuoteBlock(history)
        assertEquals("Flamme", first.author)
        val firstSplit = splitQuotedText(first.text)
        assertEquals("je suis déjà au boulot\nBonjour", firstSplit.body)
        val second = parseQuoteBlock(firstSplit.quoted!!)
        assertEquals("Benicia Moussana", second.author)
        val secondSplit = splitQuotedText(second.text)
        assertEquals("Oui je passerai", secondSplit.body)
        val third = parseQuoteBlock(secondSplit.quoted!!)
        assertEquals("Flamme", third.author)
        assertEquals("jeu. 5 nov. 2026 à 21:55", third.date)
        assertEquals("Oui je sais !", third.text)
    }

    @Test fun quoteOnlyAndTargets() {
        val quote = "Le jeu. 5 nov. 2026 à 17:43, Jonathan Matondo <j@gmail.com> a écrit :\n\n> C'est comment cousin on valide ta proposition fais l'effort de nous\n> envoyer le lien en ligne\n>"
        assertEquals(quote, quoteOnlyText(quote))
        assertNull(quoteOnlyText("Bien reçu"))
        val messages = listOf(
            "a" to "C'est comment cousin on valide ta proposition fais l'effort de nous envoyer le lien en ligne",
            "b" to "Bien reçu\n\n$quote",
        )
        assertEquals("a", findQuotedMessage(quote, messages, { it.first }, { it.second }, "b")?.first)
        assertNull(findQuotedMessage("> autre chose", messages, { it.first }, { it.second }))
    }

    @Test fun linkifySegments() {
        val s = linkify("Voir https://ex.com/a?b=1. Ou www.site.fr, ou écrire à a.b@ex.org!")
        assertEquals(LinkSegment.Url("https://ex.com/a?b=1", "https://ex.com/a?b=1"), s[1])
        assertEquals(LinkSegment.Url("www.site.fr", "https://www.site.fr"), s[3])
        assertEquals(LinkSegment.Email("a.b@ex.org", "mailto:a.b@ex.org"), s[5])
        assertEquals(LinkSegment.Text("!"), s[6])
    }
}
