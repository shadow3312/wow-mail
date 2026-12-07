package work.flamme.wouahmail.core

/**
 * Incoming email HTML sanitisation (allow-list, no dependency). Port of
 * `@wouah/core/sanitize`: never throws, anything not explicitly allowed goes.
 */

private val DROP_CONTENT = setOf("script", "style", "iframe", "object", "svg", "math", "form", "noscript", "template", "title", "head")
private val DROP_TAGS = setOf("input", "meta", "link", "base", "embed", "source", "track", "frame")
private val ALLOWED = setOf(
    "p", "br", "div", "span", "a", "b", "strong", "i", "em", "u", "ul", "ol", "li", "blockquote", "pre", "code",
    "h1", "h2", "h3", "h4", "h5", "h6", "table", "thead", "tbody", "tfoot", "tr", "td", "th", "img", "hr", "small",
    "sub", "sup", "font", "center", "s", "strike", "del", "ins", "mark", "big", "tt", "caption", "colgroup", "col",
    "section", "article", "header", "footer", "main", "figure", "figcaption", "address", "cite", "q", "abbr", "dl",
    "dt", "dd", "picture",
)
private val VOID = setOf("br", "hr", "img", "input", "meta", "link", "base", "embed", "source", "track", "area", "col", "wbr")
private val TAG_ATTRS = mapOf(
    "a" to setOf("href", "title"),
    "img" to setOf("src", "alt", "width", "height", "border"),
    "table" to setOf("width", "height", "border", "cellpadding", "cellspacing", "bgcolor"),
    "td" to setOf("colspan", "rowspan", "width", "height", "bgcolor", "nowrap"),
    "th" to setOf("colspan", "rowspan", "width", "height", "bgcolor", "nowrap"),
    "tr" to setOf("bgcolor", "height"),
    "col" to setOf("width", "span"),
    "colgroup" to setOf("width", "span"),
    "font" to setOf("color", "face", "size"),
    "blockquote" to setOf("type", "cite"),
    "ol" to setOf("start", "type"),
)
private val GLOBAL_ATTRS = setOf("style", "class", "id", "align", "valign", "dir", "lang")
private val BLOCKED_CSS = setOf("behavior", "-moz-binding", "position", "z-index")
private val URL_ATTRS = setOf("href", "src", "action")
private val CSS_PROPERTY = Regex("^-?[a-z][a-z-]*$")
private val CSS_DANGER = Regex("""expression\(|javascript:|vbscript:|@import|-moz-binding""")
private val CSS_URL = Regex("""url\(([^)]*)\)""")
private val CSS_SAFE_URL = Regex("""^url\(['"]?(https?:|data:image/)""")
private val ATTR_PATTERN = Regex("""([^\s"'=<>`]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+)))?""")
private val TAG_NAME_CHAR = Regex("[a-zA-Z0-9:_-]")

fun sanitizeCss(style: String): String {
    val kept = ArrayList<String>()
    for (declaration in style.split(';')) {
        val colon = declaration.indexOf(':')
        if (colon <= 0) continue
        val property = declaration.substring(0, colon).trim().lowercase()
        val value = declaration.substring(colon + 1).trim()
        if (!CSS_PROPERTY.matches(property) || value.isEmpty() || property in BLOCKED_CSS) continue
        val compact = value.replace("\\", "").replace(Regex("""\s+"""), "").lowercase()
        if (CSS_DANGER.containsMatchIn(compact)) continue
        if (CSS_URL.findAll(compact).any { !CSS_SAFE_URL.containsMatchIn(it.value) }) continue
        kept.add("$property: $value")
    }
    return kept.joinToString("; ")
}

private class TagToken(val name: String, val closing: Boolean, val selfClosing: Boolean, val attrs: String, val end: Int)

private fun parseTag(source: String, start: Int): TagToken? {
    var i = start + 1
    var closing = false
    if (i < source.length && source[i] == '/') { closing = true; i++ }
    val nameStart = i
    while (i < source.length && TAG_NAME_CHAR.matches(source[i].toString())) i++
    if (i == nameStart) return null
    val name = source.substring(nameStart, i).lowercase()
    val attrStart = i
    var quote: Char? = null
    while (i < source.length) {
        val c = source[i]
        if (quote != null) { if (c == quote) quote = null }
        else if (c == '"' || c == '\'') quote = c
        else if (c == '>') break
        i++
    }
    if (i >= source.length) return null
    val attrs = source.substring(attrStart, i)
    return TagToken(name, closing, Regex("""/\s*$""").containsMatchIn(attrs), attrs, i + 1)
}

private fun sanitizeUrl(value: String): String {
    val raw = value.trim()
    val compact = raw.replace(Regex("[\u0000-  ]+"), "").lowercase()
    if (compact.startsWith("javascript:") || compact.startsWith("vbscript:")) return ""
    if (compact.startsWith("data:")) return if (compact.startsWith("data:image/")) raw else ""
    return raw
}

private fun renderAttributes(name: String, attrs: String): String {
    val allowed = TAG_ATTRS[name]
    val result = StringBuilder()
    for (m in ATTR_PATTERN.findAll(attrs)) {
        val attr = m.groupValues[1].lowercase()
        if (attr.startsWith("on")) continue
        if (attr !in GLOBAL_ATTRS && (allowed == null || attr !in allowed)) continue
        var value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
        value = when {
            attr in URL_ATTRS -> sanitizeUrl(value)
            attr == "style" -> sanitizeCss(value)
            attr == "class" || attr == "id" -> value.replace(Regex("""[^\w\s-]"""), "").trim()
            else -> value
        }
        if (value.isEmpty() && attr != "nowrap") continue
        result.append(" $attr=\"").append(escapeHtml(value)).append('"')
    }
    return result.toString()
}

private fun renderTag(tag: TagToken): String {
    val attrs = renderAttributes(tag.name, tag.attrs)
    return if (tag.name == "a") "<a$attrs rel=\"noopener noreferrer\" target=\"_blank\">" else "<${tag.name}$attrs>"
}

fun sanitizeHtml(input: String?): String {
    if (input.isNullOrEmpty()) return ""
    val out = StringBuilder()
    var i = 0
    val dropStack = ArrayList<String>()
    while (i < input.length) {
        val lt = input.indexOf('<', i)
        if (lt == -1) {
            if (dropStack.isEmpty()) out.append(input, i, input.length)
            break
        }
        if (lt > i && dropStack.isEmpty()) out.append(input, i, lt)
        if (input.startsWith("<!--", lt)) {
            val end = input.indexOf("-->", lt + 4)
            i = if (end == -1) input.length else end + 3
            continue
        }
        if (input.startsWith("<!", lt) || input.startsWith("<?", lt)) {
            val end = input.indexOf('>', lt + 2)
            i = if (end == -1) input.length else end + 1
            continue
        }
        val tag = parseTag(input, lt)
        if (tag == null) {
            if (dropStack.isEmpty()) out.append('<')
            i = lt + 1
            continue
        }
        i = tag.end
        if (dropStack.isNotEmpty()) {
            if (tag.closing && tag.name == dropStack.last()) dropStack.removeAt(dropStack.lastIndex)
            continue
        }
        if (tag.closing) {
            if (tag.name in ALLOWED && tag.name !in VOID) out.append("</${tag.name}>")
            continue
        }
        if (tag.name in DROP_CONTENT) {
            if (!tag.selfClosing && tag.name !in VOID) dropStack.add(tag.name)
            continue
        }
        if (tag.name in DROP_TAGS || tag.name !in ALLOWED) continue
        out.append(renderTag(tag))
    }
    return out.toString()
}

private fun decodeEntities(input: String): String = input
    .replace(Regex("&nbsp;", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("&lt;", RegexOption.IGNORE_CASE), "<")
    .replace(Regex("&gt;", RegexOption.IGNORE_CASE), ">")
    .replace(Regex("&quot;", RegexOption.IGNORE_CASE), "\"")
    .replace("&#39;", "'")
    .replace(Regex("&#x27;", RegexOption.IGNORE_CASE), "'")
    .replace(Regex("&apos;", RegexOption.IGNORE_CASE), "'")
    .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
    .replace(Regex("&amp;", RegexOption.IGNORE_CASE), "&")

/** Email HTML to plain text: tags removed, block breaks kept, entities decoded. */
fun htmlToText(input: String?): String {
    if (input.isNullOrEmpty()) return ""
    var text = input
    text = text.replace(Regex("<!--[\\s\\S]*?-->"), " ")
    text = text.replace(Regex("""<(script|style|iframe|object|svg|math|noscript|template)\b[^>]*>[\s\S]*?</\1\s*>""", RegexOption.IGNORE_CASE), " ")
    text = text.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
    text = text.replace(Regex("""</(p|div|li|tr|h[1-6]|blockquote|ul|ol|table|pre|section|article|header|footer|main)\s*>""", RegexOption.IGNORE_CASE), "\n")
    text = text.replace(Regex("<[^>]*>"), " ")
    text = decodeEntities(text)
    return text.replace(Regex("\r\n?"), "\n")
        .replace(Regex("""[^\S\n]+"""), " ")
        .replace(Regex(" *\n *"), "\n")
        .replace(Regex("\n{2,}"), "\n")
        .trim()
}

fun buildPreview(body: String?, maxLength: Int = 120): String {
    val first = htmlToText(body ?: "").split('\n').firstOrNull()?.trim() ?: ""
    if (first.isEmpty()) return ""
    return if (first.length <= maxLength) first else first.take(maxLength) + "…"
}

fun escapeHtml(input: String?): String = (input ?: "")
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
