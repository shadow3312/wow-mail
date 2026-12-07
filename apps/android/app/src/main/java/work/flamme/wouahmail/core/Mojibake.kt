package work.flamme.wouahmail.core

/**
 * Undo "UTF-8 read as Windows-1252" mojibake (« rÃ©union », « Itâ€™s ») when
 * every character maps back to one byte and those bytes are valid UTF-8.
 */
private val CP1252_HIGH = intArrayOf(
    0x20ac, 0x81, 0x201a, 0x192, 0x201e, 0x2026, 0x2020, 0x2021, 0x2c6, 0x2030, 0x160, 0x2039, 0x152,
    0x8d, 0x17d, 0x8f, 0x90, 0x2018, 0x2019, 0x201c, 0x201d, 0x2022, 0x2013, 0x2014, 0x2dc, 0x2122,
    0x161, 0x203a, 0x153, 0x9d, 0x17e, 0x178,
)
private val SUSPECT = Regex("[ÂÃ][\u0080-¿]|â[€\u0080-¿]")

private fun strictUtf8(bytes: List<Int>): String? {
    val out = StringBuilder()
    var i = 0
    while (i < bytes.size) {
        val byte = bytes[i]
        var extra = 0
        var code = byte
        when {
            byte in 0xf0..0xf4 -> { extra = 3; code = byte and 0x07 }
            byte >= 0xe0 && byte < 0xf0 -> { extra = 2; code = byte and 0x0f }
            byte in 0xc2..0xdf -> { extra = 1; code = byte and 0x1f }
            byte >= 0x80 -> return null
        }
        for (k in 1..extra) {
            val next = bytes.getOrNull(i + k) ?: return null
            if (next and 0xc0 != 0x80) return null
            code = (code shl 6) or (next and 0x3f)
        }
        out.appendCodePoint(code)
        i += extra + 1
    }
    return out.toString()
}

fun repairMojibake(value: String): String {
    if (!SUSPECT.containsMatchIn(value)) return value
    val bytes = ArrayList<Int>()
    var i = 0
    while (i < value.length) {
        val code = value.codePointAt(i)
        i += Character.charCount(code)
        if (code < 0x100) { bytes.add(code); continue }
        val high = CP1252_HIGH.indexOf(code)
        if (high < 0) return value
        bytes.add(0x80 + high)
    }
    return strictUtf8(bytes) ?: value
}
