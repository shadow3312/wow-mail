package work.flamme.wouahmail.data

/**
 * Minimal SQL access used by the repositories: the app runs it on Android's
 * SQLite, the unit tests on sqlite-jdbc (same SQL, real engine).
 */
interface Sql {
    fun exec(sql: String)
    /** Returns the number of changed rows. */
    fun run(sql: String, vararg args: Any?): Int
    fun query(sql: String, vararg args: Any?): List<Row>
    fun <T> transaction(block: () -> T): T
}

class Row(private val values: Map<String, Any?>) {
    fun str(name: String): String = values[name]?.toString() ?: ""
    fun strOrNull(name: String): String? = values[name]?.toString()
    fun long(name: String): Long = (values[name] as? Number)?.toLong() ?: values[name]?.toString()?.toLongOrNull() ?: 0L
    fun longOrNull(name: String): Long? = (values[name] as? Number)?.toLong() ?: values[name]?.toString()?.toLongOrNull()
    fun int(name: String): Int = long(name).toInt()
    fun bool(name: String): Boolean = long(name) != 0L
}

fun Sql.first(sql: String, vararg args: Any?): Row? = query(sql, *args).firstOrNull()

/** SQLite parameter for a Kotlin value. */
fun sqlValue(v: Any?): Any? = when (v) {
    is Boolean -> if (v) 1L else 0L
    is Int -> v.toLong()
    is Enum<*> -> v.name
    else -> v
}
