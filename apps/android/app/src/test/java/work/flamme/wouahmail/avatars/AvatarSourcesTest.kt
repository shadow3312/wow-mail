package work.flamme.wouahmail.avatars

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarSourcesTest {
    @Test
    fun freeMailDomainsGetNoCompanyLogo() {
        assertTrue(AvatarSources.isFreeMail("gmail.com"))
        assertTrue(AvatarSources.isFreeMail("orange.fr"))
        assertFalse(AvatarSources.isFreeMail("akieni.com"))
        assertEquals("akieni.com", AvatarSources.domainOf(" Gatien@Akieni.COM "))
        assertNull(AvatarSources.domainOf("pas-une-adresse"))
    }

    @Test
    fun gravatarUsesSha256OfTheNormalisedAddress() {
        // sha256("myemailaddress@example.com"), checked with sha256sum.
        assertEquals(
            "https://gravatar.com/avatar/84059b07d4be67b806386c0aad8070a23f18836bbaae342275dc0a83414c32ee?s=256&d=404",
            AvatarSources.gravatarUrl("  MyEmailAddress@example.com "),
        )
    }

    @Test
    fun bimiRecordsAreRead() {
        assertEquals(
            "https://www.paypalobjects.com/marketing/web/logos/paypal_ppe.svg",
            AvatarSources.parseBimi("\"v=BIMI1; l=https://www.paypalobjects.com/marketing/web/logos/paypal_ppe.svg; a=https://x/y.pem\""),
        )
        assertNull(AvatarSources.parseBimi("\"v=BIMI1; l=; a=; lps=googlewallet-noreply-bimi\""))
        assertNull(AvatarSources.parseBimi("v=spf1 include:_spf.google.com ~all"))
        assertNull(AvatarSources.parseBimi("v=BIMI1; l=http://insecure/logo.svg"))
    }

    @Test
    fun organisationDomainComesFirst() {
        assertEquals(listOf("brand.com", "news.brand.com", "mail.news.brand.com"), AvatarSources.domainCandidates("mail.news.brand.com"))
        assertEquals(listOf("brand.co.uk", "news.brand.co.uk"), AvatarSources.domainCandidates("news.brand.co.uk"))
        assertEquals(listOf("akieni.com"), AvatarSources.domainCandidates("akieni.com"))
    }

    @Test
    fun biggestDeclaredIconWins() {
        val html = """
            <link rel="icon" href="/favicon-16.png" sizes="16x16">
            <link rel="apple-touch-icon" href="/apple.png">
            <link rel="icon" type="image/png" href="https://cdn.brand.com/icon-512.png" sizes="512x512">
            <link rel="stylesheet" href="/style.css">
            <link rel="icon" href="/logo.svg">
        """
        assertEquals(
            listOf("https://cdn.brand.com/icon-512.png", "https://brand.com/apple.png", "https://brand.com/favicon-16.png"),
            AvatarSources.iconLinks(html, "https://brand.com"),
        )
    }
}
