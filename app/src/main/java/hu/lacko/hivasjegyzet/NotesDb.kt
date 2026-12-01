package hu.lacko.hivasjegyzet

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Person(
    val key: String,
    val number: String,
    val label: String,
    val summary: String,
    val updated: Long
)

data class Note(
    val id: Long,
    val key: String,
    val text: String,
    val created: Long,
    /** A hívás kezdete, amihez kézzel kötöttük (0 = automatikus, idő alapján). */
    val callDate: Long = 0
)

/** Helyi adatbázis a telefonon – semmi nem megy fel felhőbe. */
class NotesDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx.applicationContext, "jegyzetek.db", null, 2) {

    companion object {
        @Volatile private var inst: NotesDb? = null
        fun get(ctx: Context): NotesDb =
            inst ?: synchronized(this) { inst ?: NotesDb(ctx).also { inst = it } }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE person(
                key TEXT PRIMARY KEY,
                number TEXT NOT NULL,
                label TEXT NOT NULL DEFAULT '',
                summary TEXT NOT NULL DEFAULT '',
                updated INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL(
            """CREATE TABLE note(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                key TEXT NOT NULL,
                text TEXT NOT NULL,
                created INTEGER NOT NULL,
                call_date INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX idx_note_key ON note(key)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE note ADD COLUMN call_date INTEGER NOT NULL DEFAULT 0")
    }

    fun person(key: String): Person? {
        readableDatabase.rawQuery(
            "SELECT key, number, label, summary, updated FROM person WHERE key=?", arrayOf(key)
        ).use { c ->
            return if (c.moveToFirst())
                Person(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4))
            else null
        }
    }

    fun allPersons(): List<Person> {
        val out = ArrayList<Person>()
        readableDatabase.rawQuery(
            "SELECT key, number, label, summary, updated FROM person ORDER BY updated DESC", null
        ).use { c ->
            while (c.moveToNext())
                out.add(Person(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)))
        }
        return out
    }

    /** Létrehozza vagy frissíti a számhoz tartozó adatlapot. */
    fun savePerson(key: String, number: String, label: String? = null, summary: String? = null) {
        val db = writableDatabase
        val existing = person(key)
        val cv = ContentValues().apply {
            put("key", key)
            put("number", if (number.isNotBlank()) number else existing?.number ?: key)
            put("label", label ?: existing?.label ?: "")
            put("summary", summary ?: existing?.summary ?: "")
            put("updated", System.currentTimeMillis())
        }
        db.insertWithOnConflict("person", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun touch(key: String) {
        writableDatabase.execSQL(
            "UPDATE person SET updated=? WHERE key=?",
            arrayOf<Any>(System.currentTimeMillis(), key)
        )
    }

    fun notes(key: String, limit: Int = 1000): List<Note> {
        val out = ArrayList<Note>()
        readableDatabase.rawQuery(
            "SELECT id, key, text, created, call_date FROM note WHERE key=? ORDER BY created DESC LIMIT $limit",
            arrayOf(key)
        ).use { c ->
            while (c.moveToNext()) out.add(Note(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4)))
        }
        return out
    }

    fun allNotes(): List<Note> {
        val out = ArrayList<Note>()
        readableDatabase.rawQuery("SELECT id, key, text, created, call_date FROM note ORDER BY created", null).use { c ->
            while (c.moveToNext()) out.add(Note(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4)))
        }
        return out
    }

    fun noteCount(key: String): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM note WHERE key=?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun addNote(
        key: String, number: String, text: String,
        created: Long = System.currentTimeMillis(), callDate: Long = 0
    ) {
        if (person(key) == null) savePerson(key, number)
        val cv = ContentValues().apply {
            put("key", key); put("text", text); put("created", created); put("call_date", callDate)
        }
        writableDatabase.insert("note", null, cv)
        touch(key)
    }

    fun noteExists(key: String, text: String, created: Long): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM note WHERE key=? AND text=? AND created=?",
            arrayOf(key, text, created.toString())
        ).use { c -> return c.moveToFirst() }
    }

    fun updateNote(id: Long, text: String) {
        val cv = ContentValues().apply { put("text", text) }
        writableDatabase.update("note", cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteNote(id: Long) {
        writableDatabase.delete("note", "id=?", arrayOf(id.toString()))
    }

    fun deletePerson(key: String) {
        writableDatabase.delete("note", "key=?", arrayOf(key))
        writableDatabase.delete("person", "key=?", arrayOf(key))
    }

    /** Van-e bármilyen saját adat ehhez a számhoz? */
    fun hasData(key: String): Boolean {
        val p = person(key) ?: return false
        return p.summary.isNotBlank() || p.label.isNotBlank() || noteCount(key) > 0
    }
}
