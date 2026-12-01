package hu.lacko.hivasjegyzet

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Mentés / visszaállítás JSON fájlba (pl. telefoncsere előtt). */
object Backup {

    fun export(ctx: Context, uri: Uri): Boolean = try {
        val db = NotesDb.get(ctx)
        val root = JSONObject()
        root.put("app", "hivasjegyzet")
        root.put("version", 1)
        root.put("exported", System.currentTimeMillis())
        root.put("persons", JSONArray().apply {
            db.allPersons().forEach { p ->
                put(JSONObject().apply {
                    put("key", p.key); put("number", p.number); put("label", p.label)
                    put("summary", p.summary); put("updated", p.updated)
                })
            }
        })
        root.put("notes", JSONArray().apply {
            db.allNotes().forEach { n ->
                put(JSONObject().apply {
                    put("key", n.key); put("text", n.text); put("created", n.created); put("call_date", n.callDate)
                })
            }
        })
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray()) }
        true
    } catch (e: Exception) {
        false
    }

    /** @return új jegyzetek száma, vagy -1 hiba esetén */
    fun import(ctx: Context, uri: Uri): Int = try {
        val txt = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        val root = JSONObject(txt)
        val db = NotesDb.get(ctx)
        val persons = root.optJSONArray("persons") ?: JSONArray()
        for (i in 0 until persons.length()) {
            val o = persons.getJSONObject(i)
            val key = o.getString("key")
            val existing = db.person(key)
            // Meglévő, nem üres mezőt nem írunk felül üressel.
            val label = o.optString("label").ifBlank { existing?.label ?: "" }
            val summary = o.optString("summary").ifBlank { existing?.summary ?: "" }
            db.savePerson(key, o.optString("number", key), label, summary)
        }
        val notes = root.optJSONArray("notes") ?: JSONArray()
        var added = 0
        for (i in 0 until notes.length()) {
            val o = notes.getJSONObject(i)
            val key = o.getString("key")
            val text = o.getString("text")
            val created = o.getLong("created")
            if (!db.noteExists(key, text, created)) {
                db.addNote(key, db.person(key)?.number ?: key, text, created, o.optLong("call_date", 0))
                added++
            }
        }
        added
    } catch (e: Exception) {
        -1
    }
}
