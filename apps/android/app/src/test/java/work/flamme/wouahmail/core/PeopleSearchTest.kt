package work.flamme.wouahmail.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PeopleSearchTest {
    private val now = 100L * 86_400_000
    private fun c(name: String, address: String, count: Int = 0, daysAgo: Long? = null) =
        ContactSuggestion(name, address, count, daysAgo?.let { now - it * 86_400_000 })

    @Test
    fun foundByNameOrAddressWithoutAccentsOrCase() {
        assertEquals(3, PeopleSearch.score("Sophie Lefèvre", "sophie.l@exemple.fr", "LEFEV"))
        assertEquals(3, PeopleSearch.score("Hélène Durand", "h.durand@exemple.fr", "helene"))
        assertEquals(2, PeopleSearch.score("", "gatien.mbemba@akieni.com", "mbem"))
        assertEquals(1, PeopleSearch.score("Akieni App", "app@akieni.com", "kien"))
        assertEquals(0, PeopleSearch.score("Claire Martin", "claire@exemple.fr", "lucas"))
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(3, PeopleSearch.score("Claire Martin", "claire@exemple.fr", "mar cla"))
        assertEquals(0, PeopleSearch.score("Claire Martin", "claire@exemple.fr", "claire dupont"))
    }

    @Test
    fun namesFirstThenRecentAndFrequentPeople() {
        val people = listOf(
            c("Marc Petit", "marc@exemple.fr", count = 2, daysAgo = 300),
            c("Marc Durand", "marc.durand@exemple.fr", count = 40, daysAgo = 2),
            c("Jean", "jean@marcel.fr", count = 50, daysAgo = 1), // only the address domain contains « marc »
            c("Marc Contact", "mc@exemple.fr"), // phone contact never written to
        )
        assertEquals(
            listOf("marc.durand@exemple.fr", "marc@exemple.fr", "mc@exemple.fr", "jean@marcel.fr"),
            PeopleSearch.rank(people, "marc", now).map { it.address },
        )
    }
}
