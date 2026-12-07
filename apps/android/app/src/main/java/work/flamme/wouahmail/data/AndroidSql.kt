package work.flamme.wouahmail.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** The app database on Android's SQLite. */
class AndroidSql(context: Context, name: String = "wouahmail.db") : Sql {
    private val helper = object : SQLiteOpenHelper(context, name, null, Schema.VERSION) {
        override fun onConfigure(db: SQLiteDatabase) {
            db.enableWriteAheadLogging()
        }
        override fun onCreate(db: SQLiteDatabase) {
            Schema.statements().forEach(db::execSQL)
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            Schema.migrations(oldVersion, newVersion).forEach(db::execSQL)
        }
    }
    private val db: SQLiteDatabase get() = helper.writableDatabase

    override fun exec(sql: String) = db.execSQL(sql)

    override fun run(sql: String, vararg args: Any?): Int {
        val statement = db.compileStatement(sql)
        try {
            args.forEachIndexed { i, raw ->
                when (val v = sqlValue(raw)) {
                    null -> statement.bindNull(i + 1)
                    is Long -> statement.bindLong(i + 1, v)
                    is Double -> statement.bindDouble(i + 1, v)
                    is Float -> statement.bindDouble(i + 1, v.toDouble())
                    is ByteArray -> statement.bindBlob(i + 1, v)
                    else -> statement.bindString(i + 1, v.toString())
                }
            }
            return statement.executeUpdateDelete()
        } finally {
            statement.close()
        }
    }

    override fun query(sql: String, vararg args: Any?): List<Row> {
        // Typed binding (numbers stay numbers, nulls allowed), unlike rawQuery's string args.
        val cursor = db.rawQueryWithFactory({ _, driver, table, query ->
            args.forEachIndexed { i, raw ->
                when (val v = sqlValue(raw)) {
                    null -> query.bindNull(i + 1)
                    is Long -> query.bindLong(i + 1, v)
                    is Double -> query.bindDouble(i + 1, v)
                    is Float -> query.bindDouble(i + 1, v.toDouble())
                    is ByteArray -> query.bindBlob(i + 1, v)
                    else -> query.bindString(i + 1, v.toString())
                }
            }
            SQLiteCursor(driver, table, query)
        }, sql, null, "")
        return cursor.use { c ->
            val rows = ArrayList<Row>(c.count)
            while (c.moveToNext()) {
                val map = HashMap<String, Any?>(c.columnCount)
                for (i in 0 until c.columnCount) {
                    map[c.getColumnName(i)] = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> null
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        Cursor.FIELD_TYPE_BLOB -> c.getBlob(i)
                        else -> c.getString(i)
                    }
                }
                rows.add(Row(map))
            }
            rows
        }
    }

    override fun <T> transaction(block: () -> T): T {
        val d = db
        d.beginTransaction()
        try {
            val result = block()
            d.setTransactionSuccessful()
            return result
        } finally {
            d.endTransaction()
        }
    }
}
