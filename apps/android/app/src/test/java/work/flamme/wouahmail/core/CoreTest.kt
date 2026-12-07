package work.flamme.wouahmail.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test fun threadingUsesReferencesThenSubject() {
        val root = computeThreadKey(ThreadingInput("<a@x>", null, null, "Salut"))
        val reply = computeThreadKey(ThreadingInput("<b@x>", "<a@x>", "<a@x>", "Re: Salut"))
        assertEquals(root, reply)
        val noHeaders = computeThreadKey(ThreadingInput(null, null, null, "Re: Réunion"))
        assertEquals(noHeaders, computeThreadKey(ThreadingInput(null, null, null, "TR: Réunion")))
        assertEquals(listOf("a@x", "b@y"), parseMessageIds("<a@x> <b@y> <a@x>"))
    }

    @Test fun hashMatchesTypeScript() {
        // djb2-xor of "a" in JS: ((5381<<5)+5381)^97 = 177604, base36 "3t1g".
        assertEquals("3t1g", hashString("a"))
    }

    @Test fun subjectPrefixes() {
        assertEquals("[liste] sujet", normalizeSubject("Re: TR: [liste] Fwd: Sujet"))
        assertTrue(hasSubjectPrefix("RE : coucou"))
    }

    @Test fun sanitizerDropsActiveContent() {
        val out = sanitizeHtml("""<p onclick="x()">Hi<script>evil()</script><a href="javascript:alert(1)">l</a><img src="https://t/p.gif"></p>""")
        assertFalse(out.contains("script"))
        assertFalse(out.contains("javascript"))
        assertFalse(out.contains("onclick"))
        assertTrue(out.contains("<img src=\"https://t/p.gif\">"))
        assertTrue(out.contains("rel=\"noopener noreferrer\""))
        assertEquals("Bonjour\nà tous", htmlToText("<p>Bonjour</p><div>à&nbsp;tous</div>"))
    }

    @Test fun highlightIgnoresAccents() {
        val segments = highlightSegments("La Réunion de lundi", "reunion")
        assertEquals(listOf(TextSegment("La ", false), TextSegment("Réunion", true), TextSegment(" de lundi", false)), segments)
        assertEquals("…sera la Réunion de lundi", excerptAround("Bonjour, ce sera la Réunion de lundi", "reunion", before = 8))
    }

    @Test fun mojibakeRepair() {
        assertEquals("réunion", repairMojibake("rÃ©union"))
        assertEquals("It’s", repairMojibake("Itâ€™s"))
        assertEquals("Ça va", repairMojibake("Ça va"))
    }

    @Test fun contactsAndNoReply() {
        assertTrue(isNoReplyAddress("no-reply@x.com"))
        assertFalse(isNoReplyAddress("claire@x.com"))
        listOf("accounts-noreply@google.com", "drive-shares-dm-noreply@google.com", "notifications-noreply@linkedin.com",
            "jean@noreply.github.com", "NoReply@banque.fr", "do_not_reply@x.fr", "ne-pas-repondre@impots.gouv.fr",
            "mailer-daemon@googlemail.com", "bounce+abc@x.com").forEach { assertTrue(it, isNoReplyAddress(it)) }
        // « reply » alone or inside a word is a person.
        listOf("noreen@x.fr", "replyteam.anna@x.fr", "nora.plyer@x.fr", "contact@x.fr").forEach { assertFalse(it, isNoReplyAddress(it)) }
        val list = listOf(ContactSuggestion("Nicolas Clair", "n@x.fr", 1, null), ContactSuggestion("Claire Martin", "c@x.fr", 1, null))
        assertEquals("Claire Martin", filterContacts(list, "mart").first().name)
    }

    @Test fun fileSizesAndKinds() {
        assertEquals("850 o", formatFileSize(850))
        assertEquals("12,4 Ko", formatFileSize(12_700))
        assertEquals(AttachmentKind.PDF, attachmentKind("application/octet-stream", "a.pdf"))
        assertEquals("JPEG", typeLabel("image/jpeg", "photo.jpg"))
    }

    @Test fun quietHoursWrap() {
        assertTrue(isQuietTime(QuietHours(22, 7), 23))
        assertTrue(isQuietTime(QuietHours(22, 7), 3))
        assertFalse(isQuietTime(QuietHours(22, 7), 12))
        assertFalse(isQuietTime(QuietHours(8, 8), 8))
    }

    @Test fun rulesPickMostSpecific() {
        val all = NotificationRule("1", null, RuleMatchType.ALL, "", RuleAction.SILENT, null, VibrationMode.DEFAULT, true, 1)
        val sender = NotificationRule("2", null, RuleMatchType.SENDER, "boss@x.fr", RuleAction.NOTIFY, "urgent", VibrationMode.LONG, true, 2)
        val d = evaluateRules(listOf(all, sender), RuleContext("boss@x.fr", "s"), "default", VibrationMode.DEFAULT)
        assertTrue(d.notify)
        assertEquals("urgent", d.soundId)
        assertFalse(evaluateRules(listOf(all, sender), RuleContext("x@y.fr", "s"), "default", VibrationMode.DEFAULT).notify)
    }

    @Test fun fts() {
        assertEquals("\"rendez-vous\"*", buildFtsQuery("Rendez-vous"))
        assertEquals("\"claire\" \"mar\"*", buildFtsQuery("Claire  Mar"))
    }
}
