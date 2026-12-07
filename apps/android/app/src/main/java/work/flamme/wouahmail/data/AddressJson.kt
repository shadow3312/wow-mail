package work.flamme.wouahmail.data

import work.flamme.wouahmail.core.EmailAddress

/**
 * Address lists stored as `[{"name":"…","address":"…"}]` (same shape as the
 * React Native app, so LIKE '%"address":"x"%' lookups keep working).
 */
object AddressJson {
    private fun esc(s: String) = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
    }

    fun encode(list: List<EmailAddress>): String =
        list.joinToString(",", "[", "]") { "{\"name\":\"${esc(it.name)}\",\"address\":\"${esc(it.address)}\"}" }

    fun decode(json: String?): List<EmailAddress> {
        if (json.isNullOrBlank()) return emptyList()
        val result = ArrayList<EmailAddress>()
        var i = 0
        val s = json
        fun readString(): String {
            val sb = StringBuilder()
            i++ // opening quote
            while (i < s.length && s[i] != '"') {
                if (s[i] == '\\' && i + 1 < s.length) {
                    i++
                    when (s[i]) {
                        'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'u' -> { sb.append(s.substring(i + 1, minOf(i + 5, s.length)).toIntOrNull(16)?.toChar() ?: '?'); i += 4 }
                        else -> sb.append(s[i])
                    }
                } else sb.append(s[i])
                i++
            }
            i++ // closing quote
            return sb.toString()
        }
        try {
            while (i < s.length) {
                if (s[i] == '{') {
                    var name = ""
                    var address = ""
                    i++
                    while (i < s.length && s[i] != '}') {
                        if (s[i] == '"') {
                            val key = readString()
                            while (i < s.length && s[i] != '"' && s[i] != '}') i++
                            if (i < s.length && s[i] == '"') {
                                val value = readString()
                                if (key == "name") name = value else if (key == "address") address = value
                            }
                        } else i++
                    }
                    if (address.isNotEmpty()) result.add(EmailAddress(name, address))
                }
                i++
            }
        } catch (_: Exception) {
        }
        return result
    }
}
