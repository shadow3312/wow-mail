package work.flamme.wouahmail.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailHelpTest {
    @Test
    fun appPasswordShape() {
        assertTrue(GmailHelp.isAppPassword("abcd efgh ijkl mnop"))
        assertTrue(GmailHelp.isAppPassword("abcdefghijklmnop"))
        assertFalse(GmailHelp.isAppPassword("abcd efgh ijkl"))
        assertNull(GmailHelp.checkBeforeConnect("abcd efgh ijkl mnop"))
    }

    @Test
    fun theUsualGooglePasswordIsNotSent() {
        assertTrue(GmailHelp.looksLikeAccountPassword("MonChat2024!"))
        assertTrue(GmailHelp.checkBeforeConnect("MonChat2024!")!!.contains("habituel"))
        assertTrue(GmailHelp.checkBeforeConnect("abcdefgh")!!.contains("8"))
    }

    @Test
    fun gmailAnswersBecomeInstructions() {
        assertTrue(GmailHelp.explain("[ALERT] Application-specific password required: https://support.google.com/accounts/answer/185833 (Failure)", "MonChat2024!").contains("étape 3"))
        assertTrue(GmailHelp.explain("Identifiant ou mot de passe refusé par le serveur | [AUTHENTICATIONFAILED] Invalid credentials (Failure)", "abcd efgh ijkl mnop").contains("nouveau"))
        assertTrue(GmailHelp.explain("[ALERT] Your account is not enabled for IMAP use.", "abcdefghijklmnop").contains("IMAP"))
        assertTrue(GmailHelp.explain("[ALERT] Please log in via your web browser", "abcdefghijklmnop").contains("navigateur"))
    }

    @Test
    fun accountPagesOpenOnTheRightAccount() {
        assertEquals("https://myaccount.google.com/apppasswords?authuser=jean%40exemple.fr", GmailHelp.accountUrl("apppasswords", " jean@exemple.fr "))
        assertEquals("https://myaccount.google.com/twosv", GmailHelp.accountUrl("twosv", ""))
    }

    @Test
    fun workspaceIsRecognisedFromMx() {
        assertTrue(GmailHelp.isGoogleMx(listOf("1 aspmx.l.google.com.", "5 alt1.aspmx.l.google.com.")))
        assertTrue(GmailHelp.isGoogleMx(listOf("1 smtp.google.com.")))
        assertFalse(GmailHelp.isGoogleMx(listOf("10 mx1.ovh.net.")))
    }
}
