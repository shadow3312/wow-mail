package work.flamme.wouahmail.core

/** Minimal address-list parsing and formatting for display and rule matching. */
private fun splitTopLevel(value: String): List<String> {
    val parts = ArrayList<String>()
    val current = StringBuilder()
    var inQuotes = false
    var inAngle = false
    value.forEachIndexed { i, c ->
        when {
            c == '"' && (i == 0 || value[i - 1] != '\\') -> { inQuotes = !inQuotes; current.append(c) }
            c == '<' && !inQuotes -> { inAngle = true; current.append(c) }
            c == '>' && !inQuotes -> { inAngle = false; current.append(c) }
            c == ',' && !inQuotes && !inAngle -> { parts.add(current.toString()); current.clear() }
            else -> current.append(c)
        }
    }
    if (current.isNotBlank()) parts.add(current.toString())
    return parts
}

private val ANGLE_ADDRESS = Regex("""^(.*?)<([^>]+)>\s*$""")
private val QUOTED = Regex("""^"(.*)"$""")

fun parseAddress(value: String?): EmailAddress? {
    val token = (value ?: "").trim()
    if (token.isEmpty()) return null
    ANGLE_ADDRESS.find(token)?.let { m ->
        val name = QUOTED.replace(m.groupValues[1].trim(), "$1").replace(Regex("""\\(.)"""), "$1")
        val address = m.groupValues[2].trim()
        return if (address.isNotEmpty()) EmailAddress(name.ifEmpty { address }, address) else null
    }
    val address = QUOTED.replace(token, "$1").trim()
    return if (address.contains('@')) EmailAddress(address, address) else null
}

fun parseAddressList(header: String?): List<EmailAddress> =
    if (header.isNullOrEmpty()) emptyList() else splitTopLevel(header).mapNotNull(::parseAddress)

fun formatAddress(address: EmailAddress): String {
    val name = address.name.trim()
    return if (name.isEmpty() || name.equals(address.address, ignoreCase = true)) address.address
    else "$name <${address.address}>"
}

fun extractDomain(address: String?): String {
    val raw = (address ?: "").trim()
    val bare = (Regex("<([^>]+)>").find(raw)?.groupValues?.get(1) ?: raw).trim()
    val at = bare.lastIndexOf('@')
    if (at < 0) return ""
    return bare.substring(at + 1).replace(Regex("""[>\s]+$"""), "").trim().lowercase()
}

fun isSameAddress(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)
