package work.flamme.wouahmail.data

import java.sql.Connection
import java.sql.DriverManager
import java.sql.Types

/** In-memory SQLite for unit tests (same SQL as the app). */
class JdbcSql : Sql {
    private val conn: Connection = DriverManager.getConnection("jdbc:sqlite::memory:").also { c ->
        Schema.statements().forEach { stmt -> c.createStatement().use { it.execute(stmt) } }
    }

    override fun exec(sql: String) { conn.createStatement().use { it.execute(sql) } }

    private fun bind(sql: String, args: Array<out Any?>) = conn.prepareStatement(sql).apply {
        args.forEachIndexed { i, raw ->
            when (val v = sqlValue(raw)) {
                null -> setNull(i + 1, Types.NULL)
                is Long -> setLong(i + 1, v)
                is Double -> setDouble(i + 1, v)
                is ByteArray -> setBytes(i + 1, v)
                else -> setString(i + 1, v.toString())
            }
        }
    }

    override fun run(sql: String, vararg args: Any?): Int = bind(sql, args).use { it.executeUpdate() }

    override fun query(sql: String, vararg args: Any?): List<Row> = bind(sql, args).use { st ->
        st.executeQuery().use { rs ->
            val meta = rs.metaData
            val rows = ArrayList<Row>()
            while (rs.next()) {
                val map = HashMap<String, Any?>()
                for (i in 1..meta.columnCount) map[meta.getColumnLabel(i)] = rs.getObject(i)
                rows.add(Row(map))
            }
            rows
        }
    }

    private var depth = 0

    override fun <T> transaction(block: () -> T): T {
        if (depth > 0) { depth++; try { return block() } finally { depth-- } }
        conn.autoCommit = false
        depth = 1
        try {
            val r = block()
            conn.commit()
            return r
        } catch (e: Throwable) {
            conn.rollback()
            throw e
        } finally {
            depth = 0
            conn.autoCommit = true
        }
    }
}
