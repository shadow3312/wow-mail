package work.flamme.wouahmail.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/** Full card of a phone contact, read on demand (contact sheet). */
data class ContactDetails(
    val phones: List<String>,
    val organization: String?,
    val jobTitle: String?,
    val addresses: List<String>,
    val birthday: String?,
)

/** What the phone's address book knows about an email address. */
data class PhoneContact(val name: String, val photoUri: String?, val starred: Boolean)

/**
 * Names and photos from the phone's contacts (READ_CONTACTS), the way any
 * mail app does: no Google API, works for every provider.
 */
class PhoneContacts(private val context: Context) {
    @Volatile private var cache: Map<String, PhoneContact> = emptyMap()
    @Volatile private var loadedAt = 0L

    fun hasPermission() = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun get(address: String?): PhoneContact? = address?.let { all()[it.trim().lowercase()] }

    /** Cached for a minute; [refresh] forces a reload (after the permission is granted). */
    fun all(): Map<String, PhoneContact> {
        if (System.currentTimeMillis() - loadedAt > 60_000) refresh()
        return cache
    }

    fun refresh() {
        loadedAt = System.currentTimeMillis()
        if (!hasPermission()) { cache = emptyMap(); return }
        val result = HashMap<String, PhoneContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Email.ADDRESS,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
            ContactsContract.Contacts.STARRED,
        )
        runCatching {
            context.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val address = c.getString(0)?.trim()?.lowercase() ?: continue
                    if (address.isEmpty()) continue
                    val name = c.getString(1) ?: ""
                    val existing = result[address]
                    val contact = PhoneContact(name, c.getString(2), c.getInt(3) == 1)
                    if (existing == null || (existing.photoUri == null && contact.photoUri != null)) result[address] = contact
                }
            }
        }
        cache = result
    }

    /** Phones, company, postal addresses and birthday of the contact owning [address]. */
    fun details(address: String): ContactDetails? {
        if (!hasPermission()) return null
        val r = context.contentResolver
        val contactId = runCatching {
            r.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID),
                "LOWER(${ContactsContract.CommonDataKinds.Email.ADDRESS}) = ?", arrayOf(address.trim().lowercase()), null,
            )?.use { if (it.moveToFirst()) it.getLong(0) else null }
        }.getOrNull() ?: return null
        val phones = ArrayList<String>()
        val addresses = ArrayList<String>()
        var organization: String? = null
        var jobTitle: String? = null
        var birthday: String? = null
        runCatching {
            r.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA4),
                "${ContactsContract.Data.CONTACT_ID} = ?", arrayOf(contactId.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val value = c.getString(1)?.trim().orEmpty()
                    when (c.getString(0)) {
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> if (value.isNotEmpty() && value !in phones) phones += value
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> if (value.isNotEmpty()) addresses += value.replace("\n", ", ")
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> {
                            if (value.isNotEmpty()) organization = value
                            c.getString(3)?.takeIf { it.isNotBlank() }?.let { jobTitle = it }
                        }
                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE ->
                            if (c.getInt(2) == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY && value.isNotEmpty()) birthday = value
                    }
                }
            }
        }
        return ContactDetails(phones, organization, jobTitle, addresses, birthday)
    }
}
